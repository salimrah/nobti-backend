package ma.nobti.app.activity;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.BusinessContextPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class BusinessContextAdapter implements BusinessContextPort {

    private final JdbcTemplate jdbc;

    private record Hours(LocalTime opens, LocalTime closes) {}

    @Override
    public BusinessContext at(UUID providerId, Instant moment) {
        return jdbc.query("""
                select category, time_zone, (select count(*) from provider_employee e
                    where e.provider_id = p.id and e.is_active) as staff
                from provider p where id = ?""", (row, i) -> {
            ZoneId zone = ZoneId.of(row.getString("time_zone"));
            ZonedDateTime local = moment.atZone(zone);
            Hours open = openHours(providerId, local);
            return new BusinessContext(row.getString("category"), zone, row.getInt("staff"),
                    open == null ? null : minutes(open.opens(), local.toLocalTime()),
                    open == null ? null : minutes(local.toLocalTime(), open.closes()));
        }, providerId).stream().findFirst().orElse(null);
    }

    private Hours openHours(UUID providerId, ZonedDateTime local) {
        return jdbc.query("""
                select opens_at, closes_at from business_hours where provider_id = ? and day_of_week = ?
                and not closed and opens_at is not null and closes_at is not null""",
                (row, i) -> new Hours(row.getObject("opens_at", LocalTime.class),
                        row.getObject("closes_at", LocalTime.class)),
                providerId, local.getDayOfWeek().getValue()).stream()
                .filter(day -> !local.toLocalTime().isBefore(day.opens()) && local.toLocalTime().isBefore(day.closes()))
                .findFirst().orElse(null);
    }

    private static int minutes(LocalTime from, LocalTime to) {
        return (int) Duration.between(from, to).toMinutes();
    }
}
