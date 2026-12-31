package ma.nobti.booking.application.service;

import ma.nobti.booking.domain.model.TimeRange;
import ma.nobti.booking.domain.model.DaySchedule;
import lombok.RequiredArgsConstructor;
import ma.nobti.booking.application.service.AppointmentActivity.CancelledBy;
import ma.nobti.booking.application.dto.*;
import ma.nobti.booking.domain.event.AppointmentChangedEvent.Change;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AvailabilitySlot;
import ma.nobti.booking.domain.port.AppointmentRepository;
import ma.nobti.booking.domain.port.AvailabilitySlotRepository;
import ma.nobti.booking.domain.port.AppointmentNamesPort;
import ma.nobti.booking.domain.port.BookingClientNamesPort;
import ma.nobti.booking.domain.port.ProviderBookingPolicyPort;
import ma.nobti.shared.domain.port.ProviderLookupPort;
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

    @Transactional(readOnly = true)
    public AvailableSlotsResponse getAvailableSlots(String providerId, LocalDate date, UUID serviceId) {
        UUID pid = UUID.fromString(providerId);
        ProviderBookingPolicyPort.BookingPolicy policy = bookingPolicy.policy(pid);
        ZoneId zone = policy.zone();
        List<AvailableSlotsResponse.TimeSlot> slots = List.of();
        if (policy.appointmentsEnabled()) {
            DaySchedule schedule = withBooked(pid, offeredTimes(pid, date, zone, visitLength(pid, serviceId)));
            slots = schedule.times().stream()
                    .map(time -> new AvailableSlotsResponse.TimeSlot(
                            time.start().atZone(zone).toLocalTime(), time.end().atZone(zone).toLocalTime(),
                            schedule.isBookable(time, clock.instant()),
                            time.start(), time.end()))
                    .toList();
            if (schedule.isFullyBooked(clock.instant())) {
                activity.noFreeTime(pid, date, serviceId, schedule.times().size());
            }
        }
        return new AvailableSlotsResponse(date, AvailabilitySlot.dayNumber(date), zone.getId(), slots);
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
        DaySchedule offered = offeredTimes(providerId, date, policy.zone(), visitLength(providerId, serviceId));
        TimeRange time = offered.startingAt(request.getStartTime())
                .orElseThrow(() -> new ValidationException(ErrorCode.VALIDATION_ERROR,
                        "The provider does not offer this time"));
        // Two requests can both pass this; the database then refuses the second one, also with 409.
        DaySchedule schedule = withBooked(providerId, offered);
        if (!schedule.isFree(time)) {
            throw new IllegalStateException("Time slot is already booked");
        }

        Appointment appointment = new Appointment(
            userId, providerId, serviceId, time.start(), time.end(), request.getNotes()
        );
        appointment.confirm();
        appointment = appointmentRepository.save(appointment);
        announcer.announce(Change.BOOKED, List.of(appointment));
        activity.booked(appointment, schedule.countBookable(clock.instant()));

        return toResponses(List.of(appointment), Map.of()).getFirst();
    }

    private Duration visitLength(UUID providerId, UUID serviceId) {
        if (serviceId == null) {
            return DaySchedule.STEP;
        }
        return bookingPolicy.serviceDuration(providerId, serviceId)
                .orElseThrow(() -> new ValidationException(ErrorCode.VALIDATION_ERROR,
                        "The provider does not offer this service"));
    }

    private DaySchedule offeredTimes(UUID providerId, LocalDate date, ZoneId zone, Duration visitLength) {
        List<AvailabilitySlot> availability = new ArrayList<>(
                availabilitySlotRepository.findByProviderIdAndSpecificDate(providerId, date));
        availability.addAll(availabilitySlotRepository.findByProviderIdAndDayOfWeek(
                providerId, AvailabilitySlot.dayNumber(date)));
        return DaySchedule.of(date, zone, availability, visitLength);
    }

    private DaySchedule withBooked(UUID providerId, DaySchedule schedule) {
        return schedule.span()
                .map(day -> schedule.withBooked(
                        appointmentRepository.findOccupying(providerId, day.start(), day.end())))
                .orElse(schedule);
    }

    @Transactional
    public void cancelAppointment(UUID appointmentId, UUID userId) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
            .orElseThrow(() -> new IllegalArgumentException("Appointment not found: " + appointmentId));

        if (!appointment.getUserId().equals(userId)) {
            throw new AccessDeniedException("Not authorized to cancel this appointment");
        }

        appointment.cancelByClient(clock.instant(), bookingPolicy.policy(appointment.getProviderId()).cancellationWindow());
        appointmentRepository.save(appointment);
        announcer.announce(Change.CANCELLED_BY_CLIENT, List.of(appointment));
        activity.cancelled(appointment, CancelledBy.CLIENT);
    }

    @Transactional
    public void cancelByProvider(UUID appointmentId, UUID userId) {
        Appointment appointment = findAppointment(appointmentId);
        requireProviderOwns(appointment.getProviderId(), userId);
        appointment.cancelByProvider(clock.instant());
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
                .filter(a -> a.isUpcoming(clock.instant()))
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
                        a.cancellableUntil(policies.get(a.getProviderId()).cancellationWindow())))
                .toList();
    }

    private static Set<UUID> ids(List<Appointment> appointments, Function<Appointment, UUID> id) {
        return appointments.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
