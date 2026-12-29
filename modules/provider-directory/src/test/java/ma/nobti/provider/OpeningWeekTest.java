package ma.nobti.provider;

import ma.nobti.provider.domain.model.BusinessHours;
import ma.nobti.provider.domain.model.OpeningWeek;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OpeningWeekTest {

    private static final UUID ID = UUID.randomUUID();
    private static final LocalTime NINE = LocalTime.of(9, 0);

    /** Monday and Friday from 9 to 18; the other days closed or not filled in. */
    private final OpeningWeek week = new OpeningWeek(List.of(
            BusinessHours.workingDay(ID, 1, NINE, LocalTime.of(18, 0)),
            BusinessHours.closedDay(ID, 2),
            BusinessHours.workingDay(ID, 5, NINE, LocalTime.of(18, 0))));

    @Test
    void findsTheNextOpening() {
        assertThat(next(week, "2027-01-04T08:00")).isEqualTo("2027-01-04T09:00:00Z");
        assertThat(next(week, "2027-01-04T12:00")).as("open").isNull();
        assertThat(next(week, "2027-01-04T19:00")).isEqualTo("2027-01-08T09:00:00Z");
        assertThat(next(week, "2027-01-09T10:00")).isEqualTo("2027-01-11T09:00:00Z");
    }

    @Test
    void lookAWholeWeekAheadButNotForever() {
        OpeningWeek mondays = new OpeningWeek(List.of(BusinessHours.workingDay(ID, 1, NINE, LocalTime.of(10, 0))));
        assertThat(next(mondays, "2027-01-04T11:00")).isEqualTo("2027-01-11T09:00:00Z");
        assertThat(next(new OpeningWeek(List.of()), "2027-01-04T11:00")).isNull();
    }

    private static Instant next(OpeningWeek week, String now) {
        return week.nextOpening(ZonedDateTime.of(java.time.LocalDateTime.parse(now), ZoneId.of("UTC")));
    }
}
