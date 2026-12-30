package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.ArchiveStore;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;

/**
 * Takes the person out of what is too old, and writes the files for training: one per day for events, one per
 * month for visits and hours.
 */
@Component
@RequiredArgsConstructor
public class ArchiveJob {

    private static final Logger log = LoggerFactory.getLogger(ArchiveJob.class);

    enum Kind {
        EVENTS("event", "occurred_at", "1 day", """
                select event_id, name, schema_version, occurred_at, recorded_at, source, provider_id, subject_id,
                    session_id, visit_id, props::text as props from activity.event"""),
        VISITS("visit", "known_at", "1 month", "select * from activity.visit"),
        HOURS("demand_hour", "hour_start", "1 month", "select * from activity.demand_hour");

        private final String table;
        private final String time;
        private final String length;
        private final String select;

        Kind(String table, String time, String length, String select) {
            this.table = table;
            this.time = time;
            this.length = length;
            this.select = select;
        }

        String fileName(LocalDate day) {
            return this == EVENTS
                    ? "activity/%s/%s/%s.parquet".formatted(table, day.toString().substring(0, 7), day)
                    : "activity/%s/%s.parquet".formatted(table, day.toString().substring(0, 7));
        }
    }

    /** Days with events that were stored after the file was written, for example from a phone that was offline. */
    private static final String NEW_EVENTS = """
            insert into activity.archive (kind, day)
            select 'EVENTS', n.day from (select (occurred_at at time zone 'UTC')::date as day, max(recorded_at) as newest
                from activity.event where occurred_at >= now() - interval '35 days'
                and occurred_at < date_trunc('day', now() at time zone 'UTC') at time zone 'UTC' group by 1) n
            left join activity.archive a on a.kind = 'EVENTS' and a.day = n.day
            where a.day is null or a.written_at < n.newest
            on conflict (kind, day) do update set written_at = null""";

    /** A visit changes until it ends, and an appointment can be booked months before. */
    private static final String CHANGED_VISITS = """
            insert into activity.archive (kind, day)
            select distinct 'VISITS', date_trunc('month', known_at at time zone 'UTC')::date from activity.visit
            where known_at >= now() - interval '62 days' or ended_at >= now() - interval '4 days'
            on conflict (kind, day) do update set written_at = null""";

    private static final String CHANGED_HOURS = """
            insert into activity.archive (kind, day)
            select distinct 'HOURS', date_trunc('month', hour_start at time zone 'UTC')::date
            from activity.demand_hour where hour_start >= now() - interval '4 days'
            on conflict (kind, day) do update set written_at = null""";

    /** 24 months with a person number for the events of the backend, 13 months for those of the app. */
    private static final String FORGET_EVENTS = """
            with old as (update activity.event set subject_id = null, session_id = null
                where (subject_id is not null or session_id is not null)
                and occurred_at < now() - interval '13 months'
                and (source = 'app' or occurred_at < now() - interval '24 months')
                returning occurred_at)
            insert into activity.archive (kind, day)
            select distinct 'EVENTS', (occurred_at at time zone 'UTC')::date from old
            on conflict (kind, day) do update set written_at = null""";

    private static final String FORGET_VISITS = """
            with old as (update activity.visit set subject_id = null
                where subject_id is not null and known_at < now() - interval '24 months' returning known_at)
            insert into activity.archive (kind, day)
            select distinct 'VISITS', date_trunc('month', known_at at time zone 'UTC')::date from old
            on conflict (kind, day) do update set written_at = null""";

    private final JdbcTemplate jdbc;
    private final ArchiveStore store;

    private record Todo(Kind kind, LocalDate day) {}

    @Scheduled(cron = "0 30 4 * * *")
    @SchedulerLock(name = "activity-archive", lockAtMostFor = "2h", lockAtLeastFor = "1m")
    public void everyNight() {
        for (String sql : List.of(FORGET_EVENTS, FORGET_VISITS, NEW_EVENTS, CHANGED_VISITS, CHANGED_HOURS)) {
            jdbc.update(sql);
        }
        List<Todo> todo = jdbc.query("select kind, day from activity.archive where written_at is null order by day",
                (row, i) -> new Todo(Kind.valueOf(row.getString("kind")), row.getObject("day", LocalDate.class)));
        for (Todo one : todo) {
            try {
                write(one.kind(), one.day());
            } catch (IOException | RuntimeException e) {
                // It stays in the list for the next night.
                log.error("Could not write the file {}", one.kind().fileName(one.day()), e);
            }
        }
    }

    private void write(Kind kind, LocalDate day) throws IOException {
        Path file = Files.createTempFile("activity", ".parquet");
        try {
            // Before reading, so what is stored in the meantime is newer than the file.
            var began = jdbc.queryForObject("select now()", java.sql.Timestamp.class);
            Integer rows = jdbc.query(kind.select + " where " + kind.time + " >= cast(? as timestamp) at time zone 'UTC' and "
                            + kind.time + " < (cast(? as timestamp) + interval '" + kind.length + "') at time zone 'UTC' "
                            + "order by " + kind.time,
                    (ResultSetExtractor<Integer>) result -> {
                        try {
                            return ParquetTable.write(result, file);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }, Date.valueOf(day), Date.valueOf(day));
            store.put(kind.fileName(day), file);
            jdbc.update("update activity.archive set written_at = ? where kind = ? and day = ?",
                    began, kind.name(), Date.valueOf(day));
            log.info("Wrote {} with {} rows", kind.fileName(day), rows);
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
