package ma.nobti.shared;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Guards the test setup itself: the suite must run on the migrated schema, not a generated one. */
class DatabaseMigrationTest extends AbstractIntegrationTest {

    @Test
    void schemaComesFromTheMigrations() {
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class))
                .isGreaterThan(70);
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where not success", Integer.class))
                .isZero();
    }

    @Test
    void overlappingAppointmentsAreRejectedByTheDatabase() {
        UUID provider = UUID.randomUUID();
        jdbc.update("insert into provider(id, user_id, name, category, status, created_at, updated_at) "
                + "values (?, ?, 'Booked', 'Hair', 'ACTIVE', now(), now())", provider, existingUserId());
        String insert = "insert into appointment(user_id, provider_id, start_time, end_time, status) "
                + "values (?, ?, timestamp '2030-01-01 10:00' + ?::interval, timestamp '2030-01-01 11:00', 'CONFIRMED')";
        jdbc.update(insert, existingUserId(), provider, "0 minutes");

        UUID other = existingUserId();
        assertThatThrownBy(() -> jdbc.update(insert, other, provider, "30 minutes"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("exclusion constraint");
    }
}
