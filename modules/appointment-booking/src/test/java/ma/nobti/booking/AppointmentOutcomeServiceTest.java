package ma.nobti.booking;

import ma.nobti.booking.application.dto.AppointmentOutcomesRequest.Answer;
import ma.nobti.booking.application.service.AppointmentActivity;
import ma.nobti.booking.application.service.AppointmentOutcomeService;
import ma.nobti.booking.application.service.BookingApplicationService;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AppointmentStatus;
import ma.nobti.booking.domain.port.AppointmentRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AppointmentOutcomeServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-15T20:00:00Z");

    private final AppointmentRepository appointments = mock(AppointmentRepository.class);
    private final ActivityLog activity = mock(ActivityLog.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final AppointmentOutcomeService service = new AppointmentOutcomeService(appointments,
            mock(BookingApplicationService.class), new AppointmentActivity(activity, clock), clock);
    private final UUID provider = UUID.randomUUID();

    private Appointment appointment(Duration endedAgo) {
        Appointment one = new Appointment(UUID.randomUUID(), provider, null,
                NOW.minus(endedAgo).minusSeconds(1800), NOW.minus(endedAgo), null);
        ReflectionTestUtils.setField(one, "id", UUID.randomUUID());
        one.confirm();
        when(appointments.findById(one.getId())).thenReturn(Optional.of(one));
        return one;
    }

    @Test
    void savesSeveralAnswers() {
        Appointment came = appointment(Duration.ofHours(2));
        Appointment absent = appointment(Duration.ofHours(1));

        service.answer(provider, List.of(new Answer(came.getId(), true), new Answer(absent.getId(), false)));

        assertThat(came.getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
        assertThat(absent.getStatus()).isEqualTo(AppointmentStatus.NO_SHOW);
        ArgumentCaptor<ActivityEvent> events = ArgumentCaptor.forClass(ActivityEvent.class);
        verify(activity, times(2)).record(events.capture());
        assertThat(events.getAllValues()).extracting(ActivityEvent::name)
                .containsExactly(ActivityName.APPOINTMENT_COMPLETED, ActivityName.APPOINTMENT_NO_SHOW);
        assertThat(events.getAllValues()).allSatisfy(event ->
                assertThat(event.props()).containsEntry("answeredLater", true).doesNotContainKey("minutesAfterStart"));
    }

    @Test
    void leavesAnsweredAndFutureOnesAlone() {
        Appointment cancelled = appointment(Duration.ofHours(2));
        cancelled.cancel();
        Appointment later = appointment(Duration.ofHours(-2));

        service.answer(provider, List.of(new Answer(cancelled.getId(), true), new Answer(later.getId(), false)));

        assertThat(cancelled.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(later.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        verifyNoInteractions(activity);
    }

    @Test
    void refusesAppointmentsOfOthers() {
        Appointment one = appointment(Duration.ofHours(2));

        assertThatThrownBy(() -> service.answer(UUID.randomUUID(), List.of(new Answer(one.getId(), true))))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(one.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    void recordsUnknownOnceAndChangesNothing() {
        Appointment one = appointment(Duration.ofDays(4));
        when(appointments.findNewlyUnknown(NOW.minus(Duration.ofDays(3)))).thenReturn(List.of(one));
        when(appointments.claimOutcomeUnknown(any(), any())).thenReturn(1, 0);

        assertThat(service.recordUnknown()).isOne();
        assertThat(service.recordUnknown()).isZero();

        assertThat(one.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        verify(activity, times(1)).record(any());
    }
}
