package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Makes the tables of the coming months. Without one, events go to the default table and nothing is lost. */
@Component
@RequiredArgsConstructor
public class ActivityPartitionJob {

    private final JdbcTemplate jdbc;

    @Scheduled(cron = "0 40 1 * * *")
    @SchedulerLock(name = "activity-partitions", lockAtMostFor = "5m", lockAtLeastFor = "10s")
    public void makeNextMonths() {
        jdbc.execute("select activity.make_partitions(3)");
    }
}
