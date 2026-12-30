package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** Fills the tables for training, and can build them again from the events. */
@Component
@RequiredArgsConstructor
public class ActivitySummaryJob {

    private static final Logger log = LoggerFactory.getLogger(ActivitySummaryJob.class);
    private static final int CHUNK = 500;
    /** Events that arrive late still get into their hour. */
    private static final int HOURS_AGAIN = 3;

    private final JdbcTemplate jdbc;
    private final VisitStore visits;
    private final DemandHours hours;

    @Value("${activity.enabled:false}")
    private boolean enabled;

    @Scheduled(cron = "0 5 * * * *")
    @SchedulerLock(name = "activity-hours", lockAtMostFor = "30m", lockAtLeastFor = "1m")
    public void lastHours() {
        if (enabled) {
            Instant now = Instant.now().truncatedTo(ChronoUnit.HOURS);
            for (int back = HOURS_AGAIN; back >= 1; back--) {
                hours.fill(now.minus(Duration.ofHours(back)));
            }
        }
    }

    /** Two servers can write events of one visit at the same moment, so recent visits are worked out once more. */
    @Scheduled(cron = "0 30 2 * * *")
    @SchedulerLock(name = "activity-visits", lockAtMostFor = "1h", lockAtLeastFor = "1m")
    public void recentVisits() {
        if (enabled) {
            refreshVisitsSince(Instant.now().minus(Duration.ofDays(3)));
        }
    }

    @SchedulerLock(name = "activity-rebuild", lockAtMostFor = "6h", lockAtLeastFor = "1m")
    public void rebuild() {
        List<Timestamp> first = jdbc.queryForList("select min(occurred_at) from activity.event", Timestamp.class);
        if (first.isEmpty() || first.getFirst() == null) {
            return;
        }
        Instant start = first.getFirst().toInstant();
        refreshVisitsSince(start);
        // A second time, because the history of a visit needs the ends of the visits before it.
        refreshVisitsSince(start);
        Instant now = Instant.now().truncatedTo(ChronoUnit.HOURS);
        for (Instant hour = start.truncatedTo(ChronoUnit.HOURS); hour.isBefore(now); hour = hour.plus(Duration.ofHours(1))) {
            hours.fill(hour);
        }
        log.info("Built the visits and hours again since {}", start);
    }

    private void refreshVisitsSince(Instant since) {
        List<UUID> ids = jdbc.queryForList("select visit_id from activity.event where visit_id is not null "
                + "and occurred_at >= ? group by visit_id order by min(occurred_at)", UUID.class, Timestamp.from(since));
        for (int from = 0; from < ids.size(); from += CHUNK) {
            visits.refresh(ids.subList(from, Math.min(ids.size(), from + CHUNK)));
        }
        visits.markQuality(since.minus(Duration.ofDays(60)));
    }
}
