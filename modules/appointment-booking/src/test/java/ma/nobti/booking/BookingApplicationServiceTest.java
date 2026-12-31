package ma.nobti.booking;

import java.util.List;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.Duration;
import java.time.Clock;
import ma.nobti.booking.application.dto.CreateAppointmentRequest;
import ma.nobti.booking.application.dto.AvailableSlotsResponse;
import ma.nobti.booking.application.service.AppointmentAnnouncer;
import ma.nobti.booking.application.service.BookingApplicationService;
import ma.nobti.booking.domain.event.AppointmentChangedEvent;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AppointmentStatus;
import ma.nobti.booking.domain.model.AvailabilitySlot;
import ma.nobti.booking.domain.port.AppointmentRepository;
import ma.nobti.booking.domain.port.AvailabilitySlotRepository;
import ma.nobti.shared.domain.port.ProviderLookupPort;
import ma.nobti.booking.application.service.AppointmentActivity;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.time.LocalTime;
import java.util.Optional;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingApplicationServiceTest {

    @Mock AppointmentRepository appointmentRepository;
    @Mock AvailabilitySlotRepository availabilitySlotRepository;
    @Mock ProviderLookupPort providerLookupPort;
    @Mock ma.nobti.booking.domain.port.ProviderBookingPolicyPort bookingPolicy;

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    @org.mockito.Mock ma.nobti.booking.domain.port.AppointmentNamesPort names;
    @org.mockito.Mock ma.nobti.booking.domain.port.BookingClientNamesPort clients;

    @Mock EventBus eventBus;
    @Mock ActivityLog activity;

    private BookingApplicationService service;

    private final UUID providerId = UUID.randomUUID();
    private final UUID otherProviderId = UUID.randomUUID();
    private final UUID ownerUserId = UUID.randomUUID();
    private final UUID otherUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(bookingPolicy.policy(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new ma.nobti.booking.domain.port.ProviderBookingPolicyPort.BookingPolicy(true, 0, PARIS));
        service = new BookingApplicationService(appointmentRepository, availabilitySlotRepository, providerLookupPort, bookingPolicy, names, clients,
                new AppointmentAnnouncer(names, clients, bookingPolicy, providerLookupPort, eventBus),
                new AppointmentActivity(activity, Clock.systemUTC()), Clock.systemUTC());
    }

    private Appointment appointment() {
        return new Appointment(UUID.randomUUID(), providerId, null,
                Instant.now(), Instant.now().plusSeconds(3600), null);
    }

    @Test
    @DisplayName("Appointment can be confirmed by its owning provider")
    void confirmByOwningProvider() {
        Appointment appointment = appointment();
        UUID id = UUID.randomUUID();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(appointment));
        when(providerLookupPort.findProviderIdByUserId(ownerUserId)).thenReturn(Optional.of(providerId));
        when(appointmentRepository.save(any())).thenReturn(appointment);

        service.confirmAppointment(id, ownerUserId);

        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    @DisplayName("A different provider cannot confirm the appointment (IDOR)")
    void confirmByForeignProviderIsDenied() {
        Appointment appointment = appointment();
        UUID id = UUID.randomUUID();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(appointment));
        when(providerLookupPort.findProviderIdByUserId(otherUserId)).thenReturn(Optional.of(otherProviderId));

        assertThatThrownBy(() -> service.confirmAppointment(id, otherUserId))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        verify(appointmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("A user without a provider profile cannot complete an appointment")
    void nonProviderCannotComplete() {
        Appointment appointment = appointment();
        UUID id = UUID.randomUUID();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(appointment));
        lenient().when(providerLookupPort.findProviderIdByUserId(otherUserId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.completeAppointment(id, otherUserId))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("Availability slot cannot be deactivated by a foreign provider (IDOR)")
    void removeAvailabilityByForeignProviderIsDenied() {
        AvailabilitySlot slot = new AvailabilitySlot(providerId, 1, LocalTime.of(9, 0), LocalTime.of(17, 0));
        UUID slotId = UUID.randomUUID();
        when(availabilitySlotRepository.findById(slotId)).thenReturn(Optional.of(slot));
        when(providerLookupPort.findProviderIdByUserId(otherUserId)).thenReturn(Optional.of(otherProviderId));

        assertThatThrownBy(() -> service.removeAvailabilitySlot(slotId, otherUserId))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(slot.isActive()).isTrue();
        verify(availabilitySlotRepository, never()).save(any());
    }

    @Test
    @DisplayName("The business can cancel inside the cancellation window, and the client is told")
    void cancelByProviderTellsTheClient() {
        lenient().when(bookingPolicy.policy(providerId))
                .thenReturn(new ma.nobti.booking.domain.port.ProviderBookingPolicyPort.BookingPolicy(true, 60, PARIS));
        when(names.providerNames(java.util.Set.of(providerId))).thenReturn(java.util.Map.of(providerId, "Atlas"));
        Appointment appointment = appointment();
        UUID id = UUID.randomUUID();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(appointment));
        when(providerLookupPort.findProviderIdByUserId(ownerUserId)).thenReturn(Optional.of(providerId));

        service.cancelByProvider(id, ownerUserId);

        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        var event = ArgumentCaptor.forClass(AppointmentChangedEvent.class);
        verify(eventBus).publish(event.capture());
        assertThat(event.getValue().change()).isEqualTo(AppointmentChangedEvent.Change.CANCELLED_BY_PROVIDER);
        assertThat(event.getValue().details().clientId()).isEqualTo(appointment.getUserId());
        assertThat(event.getValue().details().providerName()).isEqualTo("Atlas");
        assertThat(event.getValue().details().timeZone()).isEqualTo("Europe/Paris");
    }

    @Test
    @DisplayName("A foreign business cannot cancel, and an appointment that is over stays as it is")
    void cancelByProviderIsRefused() {
        UUID id = UUID.randomUUID();
        when(providerLookupPort.findProviderIdByUserId(otherUserId)).thenReturn(Optional.of(otherProviderId));
        when(providerLookupPort.findProviderIdByUserId(ownerUserId)).thenReturn(Optional.of(providerId));
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(appointment()));
        assertThatThrownBy(() -> service.cancelByProvider(id, otherUserId)).isInstanceOf(AccessDeniedException.class);

        when(appointmentRepository.findById(id)).thenReturn(Optional.of(new Appointment(UUID.randomUUID(), providerId,
                null, Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600), null)));
        assertThatThrownBy(() -> service.cancelByProvider(id, ownerUserId)).isInstanceOf(ValidationException.class);

        verify(appointmentRepository, never()).save(any());
        verify(eventBus, never()).publish(any());
    }

    @Test
    @DisplayName("Cancellation is rejected inside the provider's cancellation window")
    void cancelWithinWindowIsRejected() {
        Appointment appointment = new Appointment(ownerUserId, providerId, null,
                Instant.now().plusSeconds(600), Instant.now().plusSeconds(2400), null);
        UUID id = UUID.randomUUID();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(appointment));
        when(bookingPolicy.policy(providerId))
                .thenReturn(new ma.nobti.booking.domain.port.ProviderBookingPolicyPort.BookingPolicy(true, 60, PARIS));

        assertThatThrownBy(() -> service.cancelAppointment(id, ownerUserId))
                .isInstanceOfSatisfying(ma.nobti.shared.domain.exception.ValidationException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(
                                ma.nobti.shared.domain.exception.ErrorCode.APPOINTMENT_TOO_LATE_TO_CANCEL));
        verify(appointmentRepository, never()).save(any());

        when(appointmentRepository.findByUserId(ownerUserId)).thenReturn(List.of(appointment));
        ReflectionTestUtils.setField(appointment, "id", id);
        assertThat(service.getUserAppointments(ownerUserId).getFirst().getCancellableUntil())
                .isEqualTo(appointment.getStartTime().minusSeconds(3600));
    }

    private void openOn(LocalDate date, String from, String to) {
        when(availabilitySlotRepository.findByProviderIdAndSpecificDate(providerId, date)).thenReturn(List.of(
                new AvailabilitySlot(providerId, date, LocalTime.parse(from), LocalTime.parse(to))));
    }

    /** The bookable start times, as moments. */
    private List<String> starts(LocalDate date, UUID serviceId) {
        return service.getAvailableSlots(providerId.toString(), date, serviceId).getSlots().stream()
                .filter(AvailableSlotsResponse.TimeSlot::isAvailable)
                .map(slot -> slot.getStartsAt().toString()).toList();
    }

    @Test
    @DisplayName("Times are local to the provider and follow the change of the clock")
    void slotsFollowTheClockChange() {
        LocalDate winter = LocalDate.of(2099, 1, 12);
        openOn(winter, "09:00", "10:00");
        assertThat(starts(winter, null)).containsExactly("2099-01-12T08:00:00Z", "2099-01-12T08:30:00Z");

        LocalDate summer = LocalDate.of(2099, 7, 13);
        openOn(summer, "09:00", "10:00");
        assertThat(starts(summer, null)).containsExactly("2099-07-13T07:00:00Z", "2099-07-13T07:30:00Z");

        // The clock jumps from 02:00 to 03:00, so three hours on the clock are two real ones.
        LocalDate springForward = LocalDate.of(2099, 3, 29);
        openOn(springForward, "01:00", "04:00");
        assertThat(starts(springForward, null)).hasSize(4);

        // The hour from 02:00 to 03:00 happens twice.
        LocalDate fallBack = LocalDate.of(2099, 10, 25);
        openOn(fallBack, "01:00", "04:00");
        assertThat(starts(fallBack, null)).hasSize(8).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("A day until 23:59 can be booked until midnight, but not after")
    void lastSlotEndsAtMidnight() {
        LocalDate date = LocalDate.of(2099, 1, 12);
        openOn(date, "23:00", "23:59");

        assertThat(starts(date, null)).containsExactly("2099-01-12T22:00:00Z", "2099-01-12T22:30:00Z");
    }

    @Test
    @DisplayName("A visit from the evening before still blocks the first times of the day")
    void visitAcrossMidnightBlocksTheMorning() {
        LocalDate date = LocalDate.of(2099, 1, 12);
        openOn(date, "00:00", "01:00");
        when(appointmentRepository.findOccupying(any(), any(), any())).thenReturn(List.of(new Appointment(ownerUserId,
                providerId, null, Instant.parse("2099-01-11T22:00:00Z"), Instant.parse("2099-01-11T23:30:00Z"), null)));

        assertThat(starts(date, null)).containsExactly("2099-01-11T23:30:00Z");
    }

    @Test
    @DisplayName("The service sets the length, and it may run across adjoining periods")
    void serviceSetsTheLength() {
        LocalDate date = LocalDate.of(2099, 1, 12);
        UUID haircut = UUID.randomUUID();
        when(bookingPolicy.serviceDuration(providerId, haircut)).thenReturn(Optional.of(Duration.ofMinutes(75)));
        when(availabilitySlotRepository.findByProviderIdAndSpecificDate(providerId, date)).thenReturn(List.of(
                new AvailabilitySlot(providerId, date, LocalTime.of(10, 0), LocalTime.of(11, 0)),
                new AvailabilitySlot(providerId, date, LocalTime.of(9, 0), LocalTime.of(10, 0))));
        when(appointmentRepository.save(any())).thenAnswer(call -> {
            Appointment saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            return saved;
        });

        assertThat(starts(date, haircut)).containsExactly("2099-01-12T08:00:00Z", "2099-01-12T08:30:00Z");

        Instant start = Instant.parse("2099-01-12T08:30:00Z");
        var booked = service.bookAppointment(ownerUserId, new CreateAppointmentRequest(providerId.toString(),
                haircut.toString(), start, start.plus(Duration.ofDays(20)), null));
        assertThat(booked.getEndTime()).isEqualTo("2099-01-12T09:45:00Z");
    }

    @Test
    @DisplayName("Times outside the availability and services of others cannot be booked")
    void onlyOfferedTimesAndServices() {
        LocalDate date = LocalDate.of(2099, 1, 12);
        openOn(date, "09:00", "10:00");
        for (String start : List.of("2099-01-12T07:30:00Z", "2099-01-12T08:10:00Z", "2099-01-12T09:00:00Z")) {
            assertThatThrownBy(() -> service.bookAppointment(ownerUserId, new CreateAppointmentRequest(
                    providerId.toString(), null, Instant.parse(start), null, null)))
                    .as(start).isInstanceOf(ma.nobti.shared.domain.exception.ValidationException.class);
        }
        assertThatThrownBy(() -> service.bookAppointment(ownerUserId, new CreateAppointmentRequest(
                providerId.toString(), UUID.randomUUID().toString(), Instant.parse("2099-01-12T08:00:00Z"), null, null)))
                .isInstanceOf(ma.nobti.shared.domain.exception.ValidationException.class);
        verify(appointmentRepository, never()).save(any());
    }

    private ActivityEvent recorded(ActivityName name) {
        ArgumentCaptor<ActivityEvent> events = ArgumentCaptor.forClass(ActivityEvent.class);
        verify(activity, org.mockito.Mockito.atLeastOnce()).record(events.capture());
        return events.getAllValues().stream().filter(event -> event.name() == name).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("A booking is recorded with what was free, and without the notes")
    void bookingIsRecorded() {
        LocalDate date = LocalDate.of(2099, 1, 12);
        openOn(date, "09:00", "11:00");
        when(appointmentRepository.save(any())).thenAnswer(call -> {
            Appointment saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
            return saved;
        });

        service.bookAppointment(ownerUserId, new CreateAppointmentRequest(providerId.toString(), null,
                Instant.parse("2099-01-12T08:00:00Z"), null, "a private note"));

        ActivityEvent event = recorded(ActivityName.APPOINTMENT_BOOKED);
        assertThat(event.props()).containsEntry("freeTimesThatDay", 4L).containsEntry("plannedMinutes", 30L)
                .containsEntry("startsAt", "2099-01-12T08:00:00Z");
        assertThat(event.props().toString()).doesNotContain("private");
        assertThat(event.visitId()).isNotNull();
    }

    @Test
    @DisplayName("A cancellation says who cancelled and how long before")
    void cancellationIsRecorded() {
        Appointment one = new Appointment(ownerUserId, providerId, null,
                Instant.now().plus(Duration.ofHours(5)), Instant.now().plus(Duration.ofHours(6)), null);
        UUID id = UUID.randomUUID();
        when(appointmentRepository.findById(id)).thenReturn(Optional.of(one));

        service.cancelAppointment(id, ownerUserId);

        assertThat(recorded(ActivityName.APPOINTMENT_CANCELLED).props())
                .containsEntry("by", "CLIENT").containsEntry("hoursBefore", 5.0);
    }

    @Test
    @DisplayName("Closing an account is not an ordinary cancellation")
    void cancellationsOfADeletedAccount() {
        when(appointmentRepository.findByUserId(ownerUserId)).thenReturn(List.of(new Appointment(ownerUserId, providerId,
                null, Instant.now().plusSeconds(7200), Instant.now().plusSeconds(9000), null)));

        service.cancelUpcomingOfClient(ownerUserId);

        assertThat(recorded(ActivityName.APPOINTMENT_CANCELLED).props()).containsEntry("by", "ACCOUNT_DELETED");
    }

    @Test
    @DisplayName("A day on which everything is taken is recorded, a closed day is not")
    void noFreeTimeIsRecorded() {
        LocalDate date = LocalDate.of(2099, 1, 12);
        service.getAvailableSlots(providerId.toString(), date, null);
        verify(activity, never()).recordAnyway(any());

        openOn(date, "09:00", "10:00");
        when(appointmentRepository.findOccupying(any(), any(), any())).thenReturn(List.of(new Appointment(ownerUserId,
                providerId, null, Instant.parse("2099-01-12T07:00:00Z"), Instant.parse("2099-01-12T10:00:00Z"), null)));
        service.getAvailableSlots(providerId.toString(), date, null);

        verify(activity).recordAnyway(org.mockito.ArgumentMatchers.argThat(event ->
                event.name() == ActivityName.APPOINTMENT_NO_FREE_TIME && event.props().get("timesThatDay").equals(2)));
    }
}
