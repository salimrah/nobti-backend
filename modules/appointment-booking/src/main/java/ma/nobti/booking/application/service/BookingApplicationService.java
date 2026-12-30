package ma.nobti.booking.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.application.service.AppointmentActivity.CancelledBy;
import ma.nobti.booking.application.dto.*;
import ma.nobti.booking.domain.event.AppointmentChangedEvent.Change;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AppointmentStatus;
import ma.nobti.booking.domain.model.AvailabilitySlot;
import ma.nobti.booking.domain.port.AppointmentRepository;
import ma.nobti.booking.domain.port.AvailabilitySlotRepository;
import ma.nobti.booking.domain.port.service.AppointmentNamesPort;
import ma.nobti.booking.domain.port.service.BookingClientNamesPort;
import ma.nobti.booking.domain.port.service.ProviderBookingPolicyPort;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BookingApplicationService {

    private final AppointmentRepository appointmentRepository;
    private final AvailabilitySlotRepository availabilitySlotRepository;
    private final ProviderLookupPort providerLookupPort;
    private final ProviderBookingPolicyPort bookingPolicy;
    private final AppointmentNamesPort names;
    private final BookingClientNamesPort clients;
    private final AppointmentAnnouncer announcer;
    private final AppointmentActivity activity;
    private final Clock clock;

    /** A visit without a chosen service takes this long. Bookable times start at this interval. */
    private static final Duration STEP = Duration.ofMinutes(30);

    private record Period(Instant start, Instant end) {}

    @Transactional(readOnly = true)
    public AvailableSlotsResponse getAvailableSlots(String providerId, LocalDate date, UUID serviceId) {
        UUID pid = UUID.fromString(providerId);
        ProviderBookingPolicyPort.BookingPolicy policy = bookingPolicy.policy(pid);
        ZoneId zone = policy.zone();
        List<AvailableSlotsResponse.TimeSlot> slots = List.of();
        if (policy.appointmentsEnabled()) {
            List<Period> offered = offeredTimes(pid, date, zone, visitLength(pid, serviceId));
            List<Appointment> booked = appointmentsDuring(pid, offered);
            slots = offered.stream()
                    .map(slot -> new AvailableSlotsResponse.TimeSlot(
                            slot.start().atZone(zone).toLocalTime(), slot.end().atZone(zone).toLocalTime(),
                            isBookable(slot, booked),
                            slot.start(), slot.end()))
                    .toList();
            if (!offered.isEmpty() && offered.getLast().start().isAfter(clock.instant())
                    && offered.stream().noneMatch(slot -> isBookable(slot, booked))) {
                activity.noFreeTime(pid, date, serviceId, offered.size());
            }
        }
        return new AvailableSlotsResponse(date, dayNumber(date), zone.getId(), slots);
    }

    @Transactional
    public AppointmentResponse bookAppointment(UUID userId, CreateAppointmentRequest request) {
        UUID providerId = UUID.fromString(request.getProviderId());
        UUID serviceId = request.getServiceId() != null ? UUID.fromString(request.getServiceId()) : null;

        ProviderBookingPolicyPort.BookingPolicy policy = bookingPolicy.policy(providerId);
        if (!policy.appointmentsEnabled()) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Appointments are currently disabled for this provider");
        }
        LocalDate date = request.getStartTime().atZone(policy.zone()).toLocalDate();
        List<Period> times = offeredTimes(providerId, date, policy.zone(), visitLength(providerId, serviceId));
        Period slot = times.stream()
                .filter(offered -> offered.start().equals(request.getStartTime()))
                .findFirst()
                .orElseThrow(() -> new ValidationException(ErrorCode.VALIDATION_ERROR,
                        "The provider does not offer this time"));
        // Two requests can both pass this; the database then refuses the second one, also with 409.
        List<Appointment> booked = appointmentsDuring(providerId, times);
        if (!isFree(slot, booked)) {
            throw new IllegalStateException("Time slot is already booked");
        }

        Appointment appointment = new Appointment(
            userId, providerId, serviceId, slot.start(), slot.end(), request.getNotes()
        );
        appointment.confirm();
        appointment = appointmentRepository.save(appointment);
        announcer.announce(Change.BOOKED, List.of(appointment));
        activity.booked(appointment, times.stream().filter(time -> isBookable(time, booked)).count());

        return toResponses(List.of(appointment), Map.of()).getFirst();
    }

    private Duration visitLength(UUID providerId, UUID serviceId) {
        if (serviceId == null) {
            return STEP;
        }
        return bookingPolicy.serviceDuration(providerId, serviceId)
                .orElseThrow(() -> new ValidationException(ErrorCode.VALIDATION_ERROR,
                        "The provider does not offer this service"));
    }

    /** Every time of the day at which a visit of this length fits, whether it is still free or not. */
    private List<Period> offeredTimes(UUID providerId, LocalDate date, ZoneId zone, Duration length) {
        List<Period> times = new ArrayList<>();
        for (Period open : openPeriods(providerId, date, zone)) {
            for (Instant start = open.start(); !start.plus(length).isAfter(open.end()); start = start.plus(STEP)) {
                times.add(new Period(start, start.plus(length)));
            }
        }
        return times;
    }

    /** The provider's availability on that day; periods that touch or overlap count as one. */
    private List<Period> openPeriods(UUID providerId, LocalDate date, ZoneId zone) {
        List<AvailabilitySlot> availability = new ArrayList<>(
                availabilitySlotRepository.findByProviderIdAndSpecificDate(providerId, date));
        availability.addAll(availabilitySlotRepository.findByProviderIdAndDayOfWeek(providerId, dayNumber(date)));

        List<Period> periods = availability.stream()
                .filter(AvailabilitySlot::isActive)
                .map(slot -> new Period(date.atTime(slot.getStartTime()).atZone(zone).toInstant(),
                        endOf(slot, date, zone)))
                .filter(period -> period.end().isAfter(period.start()))
                .sorted(Comparator.comparing(Period::start))
                .toList();

        Deque<Period> merged = new ArrayDeque<>();
        for (Period period : periods) {
            Period last = merged.peekLast();
            if (last == null || period.start().isAfter(last.end())) {
                merged.addLast(period);
            } else if (period.end().isAfter(last.end())) {
                merged.removeLast();
                merged.addLast(new Period(last.start(), period.end()));
            }
        }
        return List.copyOf(merged);
    }

    /** 23:59 means until midnight, which a time of day cannot say. */
    private static Instant endOf(AvailabilitySlot slot, LocalDate date, ZoneId zone) {
        return slot.getEndTime().isBefore(LocalTime.of(23, 59))
                ? date.atTime(slot.getEndTime()).atZone(zone).toInstant()
                : date.plusDays(1).atStartOfDay(zone).toInstant();
    }

    private List<Appointment> appointmentsDuring(UUID providerId, List<Period> times) {
        return times.isEmpty() ? List.of()
                : appointmentRepository.findOccupying(providerId, times.getFirst().start(), times.getLast().end());
    }

    private boolean isBookable(Period time, List<Appointment> booked) {
        return time.start().isAfter(clock.instant()) && isFree(time, booked);
    }

    private static boolean isFree(Period time, List<Appointment> booked) {
        return booked.stream().noneMatch(a ->
                a.getStartTime().isBefore(time.end()) && a.getEndTime().isAfter(time.start()));
    }

    /** 0 is Sunday, as in the app and the database. */
    private static int dayNumber(LocalDate date) {
        return date.getDayOfWeek().getValue() % 7;
    }

    @Transactional
    public void cancelAppointment(UUID appointmentId, UUID userId) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
            .orElseThrow(() -> new IllegalArgumentException("Appointment not found: " + appointmentId));

        if (!appointment.getUserId().equals(userId)) {
            throw new AccessDeniedException("Not authorized to cancel this appointment");
        }

        if (clock.instant().isAfter(cancellableUntil(appointment, bookingPolicy.policy(appointment.getProviderId())))) {
            throw new ValidationException(ErrorCode.APPOINTMENT_TOO_LATE_TO_CANCEL,
                    "The cancellation window for this appointment has passed");
        }

        appointment.cancel();
        appointmentRepository.save(appointment);
        announcer.announce(Change.CANCELLED_BY_CLIENT, List.of(appointment));
        activity.cancelled(appointment, CancelledBy.CLIENT);
    }

    /** For the client; the business can cancel longer. */
    private static Instant cancellableUntil(Appointment appointment, ProviderBookingPolicyPort.BookingPolicy policy) {
        return appointment.getStartTime().minus(Duration.ofMinutes(policy.cancellationWindowMinutes()));
    }

    /** The cancellation window is only for clients: a business that must close can always cancel, and the client is told. */
    @Transactional
    public void cancelByProvider(UUID appointmentId, UUID userId) {
        Appointment appointment = findAppointment(appointmentId);
        requireProviderOwns(appointment.getProviderId(), userId);
        if (!appointment.getEndTime().isAfter(clock.instant())) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "This appointment is already over");
        }
        appointment.cancel();
        appointmentRepository.save(appointment);
        announcer.announce(Change.CANCELLED_BY_PROVIDER, List.of(appointment));
        activity.cancelled(appointment, CancelledBy.BUSINESS);
    }

    @Transactional
    public void confirmAppointment(UUID appointmentId, UUID userId) {
        Appointment appointment = findAppointment(appointmentId);
        requireProviderOwns(appointment.getProviderId(), userId);
        appointment.confirm();
        appointmentRepository.save(appointment);
        activity.confirmed(appointment);
    }

    @Transactional
    public void completeAppointment(UUID appointmentId, UUID userId) {
        Appointment appointment = findAppointment(appointmentId);
        requireProviderOwns(appointment.getProviderId(), userId);
        appointment.complete();
        appointmentRepository.save(appointment);
        activity.completed(appointment, false);
    }

    @Transactional
    public void markNoShow(UUID appointmentId, UUID userId) {
        Appointment appointment = findAppointment(appointmentId);
        requireProviderOwns(appointment.getProviderId(), userId);
        appointment.markNoShow();
        appointmentRepository.save(appointment);
        activity.noShow(appointment, false);
    }

    /** Ignores the cancellation window: the client's account is being deleted. */
    @Transactional
    public void cancelUpcomingOfClient(UUID userId) {
        announcer.announce(Change.CANCELLED_BY_CLIENT, cancelUpcoming(
                appointmentRepository.findByUserId(userId), CancelledBy.ACCOUNT_DELETED));
    }

    @Transactional
    public void cancelUpcomingOfProvider(UUID providerId) {
        announcer.announce(Change.CANCELLED_BY_PROVIDER,
                cancelUpcoming(
                appointmentRepository.findByProviderId(providerId), CancelledBy.BUSINESS_CLOSED));
    }

    private List<Appointment> cancelUpcoming(List<Appointment> appointments, CancelledBy by) {
        List<Appointment> upcoming = appointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.PENDING || a.getStatus() == AppointmentStatus.CONFIRMED)
                .filter(a -> a.getStartTime().isAfter(clock.instant()))
                .toList();
        upcoming.forEach(a -> {
            a.cancel();
            appointmentRepository.save(a);
            activity.cancelled(a, by);
        });
        return upcoming;
    }

    private Appointment findAppointment(UUID appointmentId) {
        return appointmentRepository.findById(appointmentId)
            .orElseThrow(() -> new IllegalArgumentException("Appointment not found: " + appointmentId));
    }

    /** Ensures the caller is the provider that owns the given resource. */
    private void requireProviderOwns(UUID resourceProviderId, UUID userId) {
        UUID callerProviderId = providerLookupPort.findProviderIdByUserId(userId).orElse(null);
        if (callerProviderId == null || !callerProviderId.equals(resourceProviderId)) {
            throw new AccessDeniedException("Not the provider of this resource");
        }
    }

    public List<AppointmentResponse> getUserAppointments(UUID userId) {
        return toResponses(appointmentRepository.findByUserId(userId), Map.of());
    }

    /** For the business itself: with the names of the clients. */
    public List<AppointmentResponse> getProviderAppointments(UUID providerId, LocalDate date) {
        return forBusiness(findProviderAppointments(providerId, date));
    }

    List<AppointmentResponse> forBusiness(List<Appointment> appointments) {
        return toResponses(appointments, clients.clientNames(ids(appointments, Appointment::getUserId)));
    }

    private List<Appointment> findProviderAppointments(UUID providerId, LocalDate date) {
        if (date != null) {
            ZoneId zone = bookingPolicy.policy(providerId).zone();
            Instant start = date.atStartOfDay(zone).toInstant();
            Instant end = date.plusDays(1).atStartOfDay(zone).toInstant();
            return appointmentRepository.findByProviderIdAndDateRange(providerId, start, end);
        }
        return appointmentRepository.findByProviderId(providerId);
    }

    public List<AvailabilitySlotResponse> getAvailabilitySlots(String providerId) {
        UUID pid = UUID.fromString(providerId);
        return availabilitySlotRepository.findByProviderId(pid).stream()
            .map(s -> new AvailabilitySlotResponse(
                s.getId().toString(), s.getProviderId().toString(),
                s.getDayOfWeek(), s.getSpecificDate(),
                s.getStartTime(), s.getEndTime(), s.isActive()
            ))
            .toList();
    }

    @Transactional
    public AvailabilitySlotResponse addAvailabilitySlot(CreateAvailabilitySlotRequest request) {
        UUID providerId = UUID.fromString(request.getProviderId());
        if (!request.getStartTime().isBefore(request.getEndTime())) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "The start time must be before the end time");
        }
        if (request.getSpecificDate() == null
                && (request.getDayOfWeek() == null || request.getDayOfWeek() < 0 || request.getDayOfWeek() > 6)) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Choose a date, or a day from 0 (Sunday) to 6");
        }
        AvailabilitySlot slot;
        if (request.getSpecificDate() != null) {
            slot = new AvailabilitySlot(providerId, request.getSpecificDate(), request.getStartTime(), request.getEndTime());
        } else {
            slot = new AvailabilitySlot(providerId, request.getDayOfWeek(), request.getStartTime(), request.getEndTime());
        }
        slot = availabilitySlotRepository.save(slot);
        return new AvailabilitySlotResponse(
            slot.getId().toString(), slot.getProviderId().toString(),
            slot.getDayOfWeek(), slot.getSpecificDate(),
            slot.getStartTime(), slot.getEndTime(), slot.isActive()
        );
    }

    @Transactional
    public void removeAvailabilitySlot(UUID slotId, UUID userId) {
        AvailabilitySlot slot = availabilitySlotRepository.findById(slotId)
            .orElseThrow(() -> new IllegalArgumentException("Availability slot not found: " + slotId));
        requireProviderOwns(slot.getProviderId(), userId);
        slot.deactivate();
        availabilitySlotRepository.save(slot);
    }

    private List<AppointmentResponse> toResponses(List<Appointment> appointments, Map<UUID, String> clientNames) {
        Map<UUID, String> providerNames = names.providerNames(ids(appointments, Appointment::getProviderId));
        Map<UUID, String> serviceNames = names.serviceNames(ids(appointments, Appointment::getServiceId));
        Map<UUID, ProviderBookingPolicyPort.BookingPolicy> policies = ids(appointments, Appointment::getProviderId)
                .stream().collect(Collectors.toMap(id -> id, bookingPolicy::policy));
        return appointments.stream()
                .map(a -> new AppointmentResponse(
                        a.getId().toString(), a.getUserId().toString(),
                        clientNames.get(a.getUserId()),
                        a.getProviderId().toString(),
                        providerNames.get(a.getProviderId()),
                        a.getServiceId() != null ? a.getServiceId().toString() : null,
                        a.getServiceId() != null ? serviceNames.get(a.getServiceId()) : null,
                        a.getStartTime(), a.getEndTime(),
                        a.getStatus().name(), a.getNotes(), a.getCreatedAt(),
                        cancellableUntil(a, policies.get(a.getProviderId()))))
                .toList();
    }

    private static Set<UUID> ids(List<Appointment> appointments, Function<Appointment, UUID> id) {
        return appointments.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
