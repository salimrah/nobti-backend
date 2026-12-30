package ma.nobti.regression;

import ma.nobti.activity.domain.ArchiveStore;
import ma.nobti.activity.infra.ArchiveJob;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ArchiveRegressionTest extends RegressionTestSupport {

    @Autowired ArchiveJob job;
    @MockitoBean ArchiveStore store;

    /** Without the lock that keeps a second server from doing the same. */
    private void night() {
        jdbc.update("update shedlock set lock_until = now() - interval '1 day' where name = 'activity-archive'");
        job.everyNight();
    }

    private UUID event(String source, String age) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into activity.event (event_id, name, occurred_at, source, subject_id, session_id) values "
                + "(?, 'session.started', now() - cast(? as interval), ?, gen_random_uuid(), gen_random_uuid())",
                id, age, source);
        return id;
    }

    private boolean hasPerson(UUID id) {
        return count("select count(*) from activity.event where event_id = ? and subject_id is not null", id) == 1;
    }

    private String fileOf(UUID id) {
        return jdbc.queryForObject("select 'activity/event/' || to_char(occurred_at at time zone 'UTC', "
                + "'YYYY-MM/YYYY-MM-DD') || '.parquet' from activity.event where event_id = ?", String.class, id);
    }

    @Test
    void peopleAreTakenOutAfterTheTimeLimitAndTheFileIsWrittenAgain() {
        UUID oldApp = event("app", "14 months");
        UUID server = event("server", "14 months");
        UUID oldServer = event("server", "25 months");

        night();

        assertThat(hasPerson(oldApp)).isFalse();
        assertThat(hasPerson(server)).isTrue();
        assertThat(hasPerson(oldServer)).isFalse();
        verify(store).put(eq(fileOf(oldApp)), any());
        verify(store).put(eq(fileOf(oldServer)), any());
    }

    @Test
    void aDayIsWrittenAgainOnlyWhenSomethingNewCame() {
        String file = fileOf(event("server", "3 days"));
        doThrow(new IllegalStateException("no storage")).when(store).put(any(), any());
        night();
        org.mockito.Mockito.reset(store);

        night();
        verify(store).put(eq(file), any());
        clearInvocations(store);

        night();
        verify(store, never()).put(eq(file), any());

        event("server", "3 days");
        night();
        verify(store, atLeastOnce()).put(contains(file), any());
    }

    @Test
    void theCalendarCoversTheYear() {
        assertThat(count("select count(*) from activity.calendar_day where day between '2027-01-01' and '2027-12-31'"))
                .isEqualTo(365);
        assertThat(count("select count(*) from activity.calendar_day where public_holiday is not null")).isEqualTo(18);
    }
}
