package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.QualityCheck;
import ma.nobti.activity.domain.QueueLinePort;
import ma.nobti.activity.domain.QueueLinePort.InLine;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Looks at the data of yesterday and writes an error to the log when something is wrong.
 *
 * <p>It also runs while recording is off: when it was on a week ago, someone should know.
 */
@Component
@RequiredArgsConstructor
public class QualityJob {

    private static final Logger log = LoggerFactory.getLogger(QualityJob.class);
    /** What happened just now may not be stored yet. */
    private static final Duration JUST_NOW = Duration.ofHours(1);

    private final JdbcTemplate jdbc;
    private final QueueLinePort queues;

    @Scheduled(cron = "0 0 4 * * *")
    @SchedulerLock(name = "activity-quality", lockAtMostFor = "30m", lockAtLeastFor = "1m")
    public void everyNight() {
        check(Instant.now());
    }

    public void check(Instant now) {
        Instant today = now.truncatedTo(ChronoUnit.DAYS);
        Instant yesterday = today.minus(Duration.ofDays(1));
        save(today, QualityCheck.EVENTS_AGAINST_LAST_WEEK, QualityCheck.againstLastWeek(
                eventsPerHour(yesterday), eventsPerHour(yesterday.minus(Duration.ofDays(7)))));
        save(today, QualityCheck.KNOWN_RESULTS, knownResults(now));
        save(today, QualityCheck.BUSINESSES_THAT_DO_NOT_ADD_UP, businessesThatDoNotAddUp(now));
        save(today, QualityCheck.REFUSED_EVENTS, jdbc.queryForObject(
                "select coalesce(sum(count), 0) from activity.refused_event where day = cast(? as timestamptz)::date",
                Double.class, Timestamp.from(yesterday)));
        save(today, QualityCheck.SECONDS_TO_STORE, jdbc.queryForObject("""
                select percentile_cont(0.95) within group (order by extract(epoch from recorded_at - occurred_at))
                from activity.event where source = 'server' and occurred_at >= ? and occurred_at < ?""",
                Double.class, Timestamp.from(yesterday), Timestamp.from(today)));
        save(today, QualityCheck.CALENDAR_DAYS_TO_FILL, jdbc.queryForObject("""
                select count(*) from generate_series(cast(? as timestamptz) - interval '60 days',
                    cast(? as timestamptz) + interval '60 days', interval '1 day') d
                left join activity.calendar_day c on c.day = d::date and c.country = 'MA'
                where d::date >= (select min(day) from activity.calendar_day)
                and (c.day is null or (not c.confirmed and d < cast(? as timestamptz)))""",
                Double.class, Timestamp.from(today), Timestamp.from(today), Timestamp.from(today)));
    }

    private void save(Instant day, QualityCheck check, Double value) {
        boolean failed = check.fails(value);
        jdbc.update("""
                insert into activity.quality_check (day, name, value, failed)
                values (cast(? as timestamptz)::date, ?, ?, ?)
                on conflict (day, name) do update set value = excluded.value, failed = excluded.failed,
                    checked_at = now()""", Timestamp.from(day), check.name(), value, failed);
        if (failed) {
            log.error("Data check {} failed: {}, the limit is {}", check, value, check.limit());
        }
    }

    private Map<Integer, Integer> eventsPerHour(Instant day) {
        Map<Integer, Integer> hours = new HashMap<>();
        jdbc.query("""
                select extract(hour from occurred_at at time zone 'UTC')::int as hour, count(*)::int as events
                from activity.event where source = 'server' and occurred_at >= ? and occurred_at < ? group by 1""",
                row -> {
                    hours.put(row.getInt("hour"), row.getInt("events"));
                }, Timestamp.from(day), Timestamp.from(day.plus(Duration.ofDays(1))));
        return hours;
    }

    private Double knownResults(Instant now) {
        return jdbc.queryForObject("""
                select count(*) filter (where outcome <> 'UNKNOWN')::int as known, count(*)::int as ended
                from activity.visit where ended_at >= ?""",
                (row, i) -> QualityCheck.share(row.getInt("known"), row.getInt("ended")),
                Timestamp.from(now.minus(Duration.ofDays(30))));
    }

    private Double businessesThatDoNotAddUp(Instant now) {
        List<Timestamp> began = jdbc.queryForList(
                "select min(known_at) from activity.visit where kind = 'QUEUE'", Timestamp.class);
        if (began.isEmpty() || began.getFirst() == null) {
            return null;
        }
        Instant since = began.getFirst().toInstant();
        Instant until = now.minus(JUST_NOW);
        Map<UUID, UUID> open = new HashMap<>();
        jdbc.query("select visit_id, provider_id from activity.visit where kind = 'QUEUE' and outcome is null "
                + "and known_at < ?", row -> {
                    open.put(row.getObject("visit_id", UUID.class), row.getObject("provider_id", UUID.class));
                }, Timestamp.from(until));
        Map<UUID, UUID> inLine = new HashMap<>();
        for (InLine one : queues.inLine()) {
            // Who joined before we recorded anything has no visit.
            if (!one.joinedAt().isBefore(since) && one.joinedAt().isBefore(until)) {
                inLine.put(one.visitId(), one.providerId());
            }
        }
        return (double) QualityCheck.businessesThatDoNotAddUp(open, inLine);
    }
}
