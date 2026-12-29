package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.application.DataOverview;
import ma.nobti.activity.application.DataPort;
import ma.nobti.activity.domain.QualityCheck;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class DataAdmin implements DataPort {

    private final JdbcTemplate jdbc;
    private final VisitStore visits;
    private final QualityJob quality;
    private final ActivitySummaryJob summaries;

    @Value("${activity.enabled:false}")
    private boolean enabled;

    @Override
    public void check() {
        quality.check(Instant.now());
    }

    @Override
    public void rebuild() {
        summaries.rebuild();
    }

    @Override
    public DataOverview overview() {
        List<DataOverview.Check> checks = jdbc.query("""
                select day, name, value, failed from activity.quality_check
                where day > current_date - 14 order by day desc, name""", (row, i) -> {
            QualityCheck check = QualityCheck.valueOf(row.getString("name"));
            return new DataOverview.Check(row.getObject("day", LocalDate.class), check.name(),
                    row.getObject("value", Double.class), check.limit(), check.higherIsBetter(), row.getBoolean("failed"));
        });
        List<UUID> testBusinesses = jdbc.queryForList(
                "select provider_id from activity.test_business order by marked_at", UUID.class);
        return jdbc.queryForObject("""
                select (select count(*) from activity.event) as events,
                    (select count(*) from activity.event where occurred_at > now() - interval '1 day') as last_day,
                    (select count(*) from activity.visit) as visits,
                    (select min(occurred_at) from activity.event) as since""", (row, i) -> {
            Timestamp since = row.getTimestamp("since");
            return new DataOverview(enabled, row.getLong("events"), row.getLong("last_day"), row.getLong("visits"),
                    since == null ? null : since.toInstant(), checks, testBusinesses);
        });
    }

    @Override
    public void markTest(UUID providerId, boolean test) {
        if (test) {
            jdbc.update("insert into activity.test_business (provider_id) values (?) on conflict do nothing", providerId);
        } else {
            jdbc.update("delete from activity.test_business where provider_id = ?", providerId);
        }
        visits.refreshBusiness(providerId);
    }
}
