package ma.nobti.activity;

import ma.nobti.activity.domain.QualityCheck;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class QualityCheckTest {

    @Test
    void halfOfTheEventsOfLastWeekIsAnAlarm() {
        Double half = QualityCheck.againstLastWeek(Map.of(9, 50, 10, 200), Map.of(9, 100, 10, 100));

        assertThat(half).isEqualTo(50);
        assertThat(QualityCheck.EVENTS_AGAINST_LAST_WEEK.fails(half)).isTrue();
        assertThat(QualityCheck.EVENTS_AGAINST_LAST_WEEK.fails(51.0)).isFalse();
    }

    @Test
    void recordingThatWasSwitchedOffIsAnAlarm() {
        assertThat(QualityCheck.againstLastWeek(Map.of(), Map.of(9, 100))).isZero();
        // Also when every single hour was quiet.
        assertThat(QualityCheck.againstLastWeek(Map.of(), Map.of(9, 15, 10, 15))).isZero();
    }

    @Test
    void aFewEventsSayNothing() {
        assertThat(QualityCheck.againstLastWeek(Map.of(), Map.of(9, 5))).isNull();
        assertThat(QualityCheck.againstLastWeek(Map.of(), Map.of())).isNull();
        assertThat(QualityCheck.EVENTS_AGAINST_LAST_WEEK.fails(null)).isFalse();
        assertThat(QualityCheck.share(1, 19)).isNull();
    }

    @Test
    void theLimitsArePartOfWhatIsGood() {
        assertThat(QualityCheck.KNOWN_RESULTS.fails(90.0)).isFalse();
        assertThat(QualityCheck.KNOWN_RESULTS.fails(89.9)).isTrue();
        assertThat(QualityCheck.REFUSED_EVENTS.fails(0.0)).isFalse();
        assertThat(QualityCheck.REFUSED_EVENTS.fails(1.0)).isTrue();
        assertThat(QualityCheck.SECONDS_TO_STORE.fails(10.5)).isTrue();
    }

    @Test
    void openVisitsMustBeThePeopleInLine() {
        UUID salon = UUID.randomUUID();
        UUID garage = UUID.randomUUID();
        UUID same = UUID.randomUUID();
        Map<UUID, UUID> line = Map.of(same, salon);

        assertThat(QualityCheck.businessesThatDoNotAddUp(line, line)).isZero();
        assertThat(QualityCheck.businessesThatDoNotAddUp(
                Map.of(same, salon, UUID.randomUUID(), garage, UUID.randomUUID(), garage), line)).isEqualTo(1);
        assertThat(QualityCheck.businessesThatDoNotAddUp(Map.of(), line)).isEqualTo(1);
    }
}
