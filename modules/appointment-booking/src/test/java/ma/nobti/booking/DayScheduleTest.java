package ma.nobti.booking;

import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AvailabilitySlot;
import ma.nobti.booking.domain.model.DaySchedule;
import ma.nobti.booking.domain.model.TimeRange;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DayScheduleTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final LocalDate DAY = LocalDate.of(2099, 1, 12);
    private static final Instant NINE = Instant.parse("2099-01-12T08:00:00Z");
    private static final UUID PROVIDER = UUID.randomUUID();

    private static AvailabilitySlot open(String from, String to) {
        return new AvailabilitySlot(PROVIDER, DAY, LocalTime.parse(from), LocalTime.parse(to));
    }

    private static DaySchedule schedule(int minutes, AvailabilitySlot... open) {
        return DaySchedule.of(DAY, PARIS, List.of(open), Duration.ofMinutes(minutes));
    }

    private static Appointment appointment(Instant start, int minutes) {
        return new Appointment(UUID.randomUUID(), PROVIDER, null, start, start.plus(Duration.ofMinutes(minutes)), null);
    }

    @Test
    void visitsThatFollowEachOtherDoNotOverlap() {
        TimeRange first = TimeRange.startingAt(NINE, Duration.ofMinutes(30));

        assertThat(first.overlaps(TimeRange.startingAt(first.end(), Duration.ofMinutes(30)))).isFalse();
        assertThat(first.overlaps(TimeRange.startingAt(NINE.plusSeconds(60), Duration.ofMinutes(5)))).isTrue();
        assertThatThrownBy(() -> new TimeRange(NINE, NINE.minusSeconds(1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aVisitMustFitIntoTheOpeningHours() {
        assertThat(schedule(45, open("09:00", "10:30")).times()).extracting(TimeRange::start)
                .containsExactly(NINE, NINE.plusSeconds(1800));
        assertThat(schedule(45, open("09:00", "09:30")).span()).isEmpty();
        assertThat(schedule(30).isFullyBooked(NINE)).isFalse();
    }

    @Test
    void aVisitRunsAcrossPeriodsThatTouchButNotAcrossABreak() {
        assertThat(schedule(60, open("10:00", "10:30"), open("09:00", "10:00")).times()).hasSize(2);
        assertThat(schedule(60, open("10:15", "10:45"), open("09:00", "10:00")).times()).hasSize(1);
    }

    @Test
    void knowsWhatIsTaken() {
        DaySchedule day = schedule(30, open("09:00", "10:30")).withBooked(List.of(appointment(NINE, 30)));
        TimeRange nine = day.startingAt(NINE).orElseThrow();
        Instant dayBefore = NINE.minus(Duration.ofDays(1));

        assertThat(day.isFree(nine)).isFalse();
        assertThat(day.countBookable(dayBefore)).isEqualTo(2);
        assertThat(day.countBookable(NINE.plusSeconds(1800))).isOne();
        assertThat(day.startingAt(NINE.plusSeconds(60))).isEmpty();

        DaySchedule full = day.withBooked(List.of(appointment(NINE, 90)));
        assertThat(full.isFullyBooked(dayBefore)).isTrue();
        assertThat(full.isFullyBooked(NINE.plus(Duration.ofDays(1)))).isFalse();
    }

    @Test
    void openingHoursMustMakeSense() {
        assertThatThrownBy(() -> open("10:00", "10:00")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new AvailabilitySlot(PROVIDER, 7, LocalTime.of(9, 0), LocalTime.of(10, 0)))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> new AvailabilitySlot(PROVIDER, (Integer) null, LocalTime.of(9, 0), LocalTime.of(10, 0)))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void theBusinessCanCancelLongerThanTheClient() {
        Appointment one = appointment(NINE, 30);
        Duration window = Duration.ofHours(2);

        assertThatThrownBy(() -> one.cancelByClient(NINE.minusSeconds(7199), window))
                .isInstanceOfSatisfying(ValidationException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.APPOINTMENT_TOO_LATE_TO_CANCEL));
        assertThatThrownBy(() -> one.cancelByProvider(NINE.plusSeconds(1800))).isInstanceOf(ValidationException.class);
        assertThat(one.isUpcoming(NINE.minusSeconds(1))).isTrue();

        one.cancelByProvider(NINE.plusSeconds(60));
        assertThat(one.isUpcoming(NINE.minusSeconds(1))).isFalse();

        Appointment inTime = appointment(NINE, 30);
        inTime.cancelByClient(NINE.minus(window), window);
        assertThat(inTime.isUpcoming(NINE.minus(window))).isFalse();
    }
}
