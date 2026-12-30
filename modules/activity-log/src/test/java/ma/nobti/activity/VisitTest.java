package ma.nobti.activity;

import ma.nobti.activity.domain.PausedTime;
import ma.nobti.activity.domain.RecordedEvent;
import ma.nobti.activity.domain.Visit;
import ma.nobti.shared.domain.activity.ActivityName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VisitTest {

    private static final ZoneId CASABLANCA = ZoneId.of("Africa/Casablanca");
    private static final Instant NINE = Instant.parse("2026-12-29T09:00:00Z"); // a Tuesday
    private static final UUID VISIT = UUID.randomUUID();
    private static final UUID PROVIDER = UUID.randomUUID();

    private static RecordedEvent event(ActivityName name, int minutes, Map<String, Object> props) {
        return new RecordedEvent(name, NINE.plusSeconds(minutes * 60L), PROVIDER, UUID.randomUUID(), VISIT, props);
    }

    private static final RecordedEvent JOINED = event(ActivityName.QUEUE_JOINED, 0,
            Map.of("ahead", 2, "promisedMin", 20, "promisedMax", 40, "serviceId", "not-an-id"));
    private static final RecordedEvent STARTED = event(ActivityName.QUEUE_TURN_STARTED, 30, Map.of("waitedMinutes", 30.0));

    private static Visit visit(RecordedEvent... events) {
        return Visit.of(List.of(events), "Barber", CASABLANCA).orElseThrow();
    }

    @Test
    void aFullVisitWhateverTheOrder() {
        RecordedEvent completed = event(ActivityName.QUEUE_COMPLETED, 45,
                Map.of("serviceMinutes", 15, "nextStarted", true));

        Visit visit = visit(completed, JOINED, STARTED);

        assertThat(visit).isEqualTo(visit(JOINED, STARTED, completed));
        assertThat(visit.outcome()).isEqualTo("COMPLETED");
        assertThat(visit.waitedMinutes()).isEqualTo(30.0);
        assertThat(visit.serviceMinutes()).isEqualTo(15.0);
        assertThat(visit.localMinuteOfDay()).isEqualTo(540);
        assertThat(visit.localWeekday()).isEqualTo(2);
        assertThat(visit.quality()).isEqualTo("OK");
        assertThat(visit.serviceId()).isNull();
    }

    @Test
    void stillWaiting() {
        assertThat(visit(JOINED).outcome()).isNull();
        assertThat(visit(JOINED).endedAt()).isNull();
    }

    @Test
    void withoutItsBeginningThereIsNoVisit() {
        assertThat(Visit.of(List.of(STARTED), null, CASABLANCA)).isEmpty();
    }

    @Test
    void whenNobodyWasWaitingTheServiceTimeIsDoubtful() {
        assertThat(visit(JOINED, STARTED, event(ActivityName.QUEUE_COMPLETED, 95,
                Map.of("serviceMinutes", 65, "nextStarted", false))).quality()).isEqualTo("LAST_IN_LINE");
    }

    @Test
    void theOwnerForgotToEndTheService() {
        Visit visit = visit(JOINED, STARTED, event(ActivityName.QUEUE_ENDED_EARLY, 600,
                Map.of("reason", "ABANDONED", "wasServed", true)));

        assertThat(visit.outcome()).isEqualTo("ABANDONED");
        assertThat(visit.quality()).isEqualTo("SERVICE_NOT_ENDED");
    }

    @Test
    void anAppointmentHasTheHourOfItsStart() {
        // Until 20 September 2026 Morocco was one hour ahead of world time, since then it is not.
        RecordedEvent booked = event(ActivityName.APPOINTMENT_BOOKED, 0, Map.of("startsAt", "2026-09-10T10:00:00Z"));
        Visit visit = visit(booked, event(ActivityName.APPOINTMENT_CANCELLED, 5, Map.of("by", "CLIENT")));

        assertThat(visit.kind()).isEqualTo("APPOINTMENT");
        assertThat(visit.localMinuteOfDay()).isEqualTo(11 * 60);
        assertThat(visit.knownAt()).isEqualTo(NINE);
        assertThat(visit.outcome()).isEqualTo("CANCELLED_CLIENT");
    }

    @Test
    void aLateAnswerReplacesUnknown() {
        assertThat(visit(event(ActivityName.APPOINTMENT_BOOKED, 0, Map.of()),
                event(ActivityName.APPOINTMENT_OUTCOME_UNKNOWN, 100, Map.of()),
                event(ActivityName.APPOINTMENT_NO_SHOW, 200, Map.of())).outcome()).isEqualTo("NO_SHOW");
    }

    @Test
    void pausedTimeOfAnHour() {
        Instant end = NINE.plusSeconds(3600);
        List<RecordedEvent> changes = List.of(event(ActivityName.QUEUE_RESUMED, 10, Map.of()),
                event(ActivityName.QUEUE_PAUSED, 40, Map.of()), event(ActivityName.QUEUE_CLOSED, 50, Map.of()));

        assertThat(PausedTime.minutes(ActivityName.QUEUE_PAUSED, changes, NINE, end)).isEqualTo(30);
        assertThat(PausedTime.minutes(null, changes, NINE, end)).isEqualTo(20);
        assertThat(PausedTime.minutes(null, List.of(), NINE, end)).isZero();
        assertThat(PausedTime.minutes(ActivityName.QUEUE_CLOSED, List.of(), NINE, end)).isEqualTo(60);
    }
}
