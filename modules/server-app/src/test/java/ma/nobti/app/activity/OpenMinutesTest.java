package ma.nobti.app.activity;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class OpenMinutesTest {

    private static int open(int hour, String from, String to) {
        ZonedDateTime tuesday = ZonedDateTime.of(2026, 12, 29, hour, 0, 0, 0, ZoneId.of("Africa/Casablanca"));
        return BusinessContextAdapter.openMinutes(tuesday, 2, LocalTime.parse(from), LocalTime.parse(to));
    }

    @Test
    void countsOnlyThisHour() {
        assertThat(open(10, "09:00", "18:00")).isEqualTo(60);
        assertThat(open(9, "09:20", "18:00")).isEqualTo(40);
        assertThat(open(17, "09:00", "17:15")).isEqualTo(15);
        assertThat(open(20, "09:00", "18:00")).isZero();
        assertThat(open(23, "00:00", "23:59")).isEqualTo(60);
    }

    @Test
    void otherDaysDoNotCount() {
        ZonedDateTime wednesday = ZonedDateTime.of(2026, 12, 30, 10, 0, 0, 0, ZoneId.of("Africa/Casablanca"));
        assertThat(BusinessContextAdapter.openMinutes(wednesday, 2, LocalTime.of(9, 0), LocalTime.of(18, 0))).isZero();
    }
}
