package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.BusinessContextPort;
import ma.nobti.activity.domain.PausedTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** One row per business and hour. Hours in which it was open and nobody came count too. */
@Component
@RequiredArgsConstructor
public class DemandHours {

    private static final String COUNTS = """
            insert into activity.demand_hour as d (provider_id, hour_start, joined, completed, left_early, no_show,
                booked, refused, page_views, average_wait_minutes, longest_queue, staff_on_duty)
            select provider_id, cast(? as timestamptz),
                count(*) filter (where name = 'queue.joined'),
                count(*) filter (where name in ('queue.completed', 'appointment.completed')
                    and not coalesce((props->>'answeredLater')::boolean, false)),
                count(*) filter (where name = 'queue.ended_early' and props->>'reason' = 'LEFT'),
                count(*) filter (where (name = 'queue.ended_early' and props->>'reason' = 'NO_SHOW')
                    or (name = 'appointment.no_show' and not coalesce((props->>'answeredLater')::boolean, false))),
                count(*) filter (where name = 'appointment.booked'),
                count(*) filter (where name = 'queue.join_refused'),
                count(*) filter (where name = 'business.viewed'),
                avg((props->>'waitedMinutes')::real) filter (where name = 'queue.turn_started'),
                max((props->>'waiting')::int) filter (where name = 'queue.state'),
                max((props->>'staff')::int) filter (where name = 'queue.state')
            from activity.event where provider_id is not null and occurred_at >= ? and occurred_at < ?
            group by provider_id
            on conflict (provider_id, hour_start) do update set joined = excluded.joined,
                completed = excluded.completed, left_early = excluded.left_early, no_show = excluded.no_show,
                booked = excluded.booked, refused = excluded.refused, page_views = excluded.page_views,
                average_wait_minutes = excluded.average_wait_minutes, longest_queue = excluded.longest_queue,
                staff_on_duty = coalesce(excluded.staff_on_duty, d.staff_on_duty)""";

    private final JdbcTemplate jdbc;
    private final BusinessContextPort businesses;
    private final RecordedEvents events;

    /**
     * Can run again for the same hour. The opening time stays as it was first stored, because the hours of the
     * business may have changed since.
     */
    public void fill(Instant hour) {
        Timestamp start = Timestamp.from(hour);
        Instant end = hour.plus(Duration.ofHours(1));
        businesses.openMinutes(hour).forEach((providerId, minutes) -> jdbc.update(
                "insert into activity.demand_hour (provider_id, hour_start, open_minutes) values (?, ?, ?) "
                        + "on conflict (provider_id, hour_start) do nothing", providerId, start, minutes));
        jdbc.update(COUNTS, start, start, Timestamp.from(end));
        for (UUID providerId : jdbc.queryForList(
                "select provider_id from activity.demand_hour where hour_start = ?", UUID.class, start)) {
            int paused = PausedTime.minutes(events.lastStatusBefore(providerId, hour),
                    events.statusChanges(providerId, hour, end), hour, end);
            jdbc.update("update activity.demand_hour set paused_minutes = ? where provider_id = ? and hour_start = ?",
                    paused, providerId, start);
        }
    }
}
