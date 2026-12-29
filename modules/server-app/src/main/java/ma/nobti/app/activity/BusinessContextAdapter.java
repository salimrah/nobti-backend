package ma.nobti.app.activity;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.Area;
import ma.nobti.activity.domain.BusinessContextPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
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

    @Override
    public Set<Area> areas() {
        return new HashSet<>(jdbc.query("select latitude, longitude from provider where status = 'ACTIVE' "
                + "and latitude is not null and longitude is not null",
                (row, i) -> Area.of(row.getDouble("latitude"), row.getDouble("longitude"))));
    }

    @Override
    public Map<UUID, Integer> openMinutes(Instant hour) {
        Map<UUID, Integer> open = new HashMap<>();
        jdbc.query("""
                select h.provider_id, p.time_zone, h.day_of_week, h.opens_at, h.closes_at
                from business_hours h join provider p on p.id = h.provider_id
                where p.status = 'ACTIVE' and not h.closed and h.opens_at is not null and h.closes_at is not null""",
                row -> {
                    int minutes = openMinutes(hour.atZone(ZoneId.of(row.getString("time_zone"))), row.getInt("day_of_week"),
                            row.getObject("opens_at", LocalTime.class), row.getObject("closes_at", LocalTime.class));
                    if (minutes > 0) {
                        open.merge(row.getObject("provider_id", UUID.class), minutes, Integer::sum);
                    }
                });
        return open;
    }

    /** @param hour the beginning of the hour, in the zone of the business */
    static int openMinutes(ZonedDateTime hour, int day, LocalTime opens, LocalTime closes) {
        if (hour.getDayOfWeek().getValue() != day) {
            return 0;
        }
        int start = hour.toLocalTime().toSecondOfDay() / 60;
        int from = Math.max(start, opens.toSecondOfDay() / 60);
        // 23:59 means until midnight.
        int until = closes.isBefore(LocalTime.of(23, 59)) ? closes.toSecondOfDay() / 60 : 24 * 60;
        return Math.max(0, Math.min(start + 60, until) - from);
    }

    private static int minutes(LocalTime from, LocalTime to) {
        return (int) Duration.between(from, to).toMinutes();
    }
}
