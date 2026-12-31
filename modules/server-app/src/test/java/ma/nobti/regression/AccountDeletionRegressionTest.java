package ma.nobti.regression;

import ma.nobti.identity.infra.job.UserPurgeJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AccountDeletionRegressionTest extends RegressionTestSupport {

    /** Records that others still need. They keep the id of the emptied user row. */
    private static final Set<String> KEPT = Set.of("users.id", "provider.user_id", "provider_rating.customer_id",
            "queue_member.client_id", "appointment.user_id", "payment_transaction.user_id", "gift_card.buyer_id",
            "gift_card.redeemer_id", "referral.referrer_id", "referral.referee_id", "security_logs.user_id");

    @Autowired UserPurgeJob purgeJob;

    @BeforeEach
    void releaseJobLock() {
        // Expire the lock: ShedLock remembers the row, and never takes a lock whose row was deleted.
        jdbc.update("update shedlock set lock_until = now() - interval '1 hour' where name = 'user-purge'");
    }

    @Test
    void deletedAccountIsMarkedDeletedAndCannotBeUsed() {
        TestUser user = newUser();

        assertThat(call("DELETE", "/api/v1/users/me", user.token(), null).status()).isEqualTo(204);

        assertThat(count("select count(*) from users where id = ? and deleted_at is not null", user.id())).isOne();
        assertThat(profileStatus(user.token())).isEqualTo(401);
        assertThat(tryLogin(user.email(), PASSWORD).isSuccess()).isFalse();
        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
    }

    @Test
    void purgeRemovesAUserWhoHasSessions() {
        TestUser user = newUser();
        jdbc.update("update users set status = 'DELETED', deleted_at = now() - interval '40 days' where id = ?",
                user.id());

        purgeJob.purgeDeletedUsers();

        assertThat(count("select count(*) from refresh_tokens where user_id = ?", user.id())).isZero();
        assertThat(tryLogin(user.email(), PASSWORD).isSuccess()).isFalse();
    }

    @Test
    void deletionWithdrawsTheUserAndAllowsANewSignUp() {
        TestProvider salon = newProvider();
        TestUser client = newUser();
        created(join(salon, client));
        TestProvider closing = newProvider();
        TestUser waiting = newUser();
        created(join(closing, waiting));

        assertThat(call("DELETE", "/api/v1/users/me", client.token(), null).status()).isEqualTo(204);
        assertThat(call("DELETE", "/api/v1/users/me", closing.token(), null).status()).isEqualTo(204);

        assertThat(count("select count(*) from queue_member where client_id = ? and status <> 'CANCELLED'",
                client.id())).isZero();
        assertThat(jdbc.queryForObject("select status from provider where id = ?", String.class, closing.id()))
                .isEqualTo("INACTIVE");
        assertThat(jdbc.queryForObject("select status from queue where provider_id = ?", String.class, closing.id()))
                .isEqualTo("CLOSED");
        created(call("POST", "/api/v1/auth/signup", null, Map.of("email", client.email(), "password", PASSWORD,
                "firstName", "New", "lastName", "Start")));
    }

    @Test
    void purgeLeavesNoPersonalData() {
        TestProvider salon = newProvider();
        TestProvider user = newProvider(); // a provider that is also a client
        created(join(salon, user.owner()));
        created(call("POST", "/api/v1/providers/" + salon.id() + "/ratings?value=5", user.token(), null));
        created(call("POST", "/api/v1/providers/" + salon.id() + "/questions", user.token(),
                Map.of("question", "Are you open?")));
        created(call("POST", "/api/v1/providers/self/employees", user.token(), Map.of("name", "Sam", "role", "Barber")));
        jdbc.update("insert into appointment(user_id, provider_id, start_time, end_time, status) "
                + "values (?, ?, now() + interval '3 days', now() + interval '73 hours', 'CONFIRMED')",
                user.owner().id(), salon.id());
        created(call("DELETE", "/api/v1/users/me", user.token(), null));
        UUID id = user.owner().id();
        eventually(() -> assertThat(count("select count(*) from notification where user_id = ? "
                + "and type = 'appointment.cancelled_by_client'", salon.owner().id())).isOne());
        // The purge comes 30 days after the deletion, when the follow-up work is long done.
        eventually(() -> assertThat(count("select count(*) from event_task where payload like ?", "%" + id + "%"))
                .isZero());
        jdbc.update("update users set deleted_at = now() - interval '40 days' where id = ?", id);

        purgeJob.purgeDeletedUsers();

        assertThat(count("select count(*) from users where id = ? and purged_at is not null and status = 'DELETED'"
                + " and primary_email is null and primary_email_hash is null and primary_phone is null", id)).isOne();
        assertThat(jdbc.queryForObject("select name from provider where id = ?", String.class, user.id()))
                .isEqualTo("Deleted provider");
        assertThat(count("select count(*) from provider_employee where name = 'Sam' and provider_id = ?", user.id()))
                .isZero();
        assertThat(columnsContaining(id)).isSubsetOf(KEPT);
        assertThat(count("select count(*) from activity.subject where user_id = ?", id)).isZero();
    }

    @Test
    void oneFailedPurgeDoesNotStopTheOthers() {
        TestUser failing = newUser();
        TestUser other = newUser();
        for (TestUser user : List.of(failing, other)) {
            jdbc.update("update users set status = 'DELETED', deleted_at = now() - interval '40 days' where id = ?",
                    user.id());
        }
        jdbc.execute("create table purge_blocker (id uuid references user_profile(id))");
        try {
            jdbc.update("insert into purge_blocker select id from user_profile where user_id = ?", failing.id());

            purgeJob.purgeDeletedUsers();

            assertThat(count("select count(*) from users where id = ? and purged_at is null", failing.id())).isOne();
            assertThat(count("select count(*) from refresh_tokens where user_id = ?", failing.id())).isOne();
            assertThat(count("select count(*) from users where id = ? and purged_at is not null", other.id())).isOne();
        } finally {
            jdbc.execute("drop table purge_blocker");
        }
    }

    /** Every table.column in the database that holds this id. */
    private Set<String> columnsContaining(UUID id) {
        Set<String> found = new TreeSet<>();
        jdbc.queryForList("select c.table_name, c.column_name from information_schema.columns c"
                + " join information_schema.tables t on t.table_name = c.table_name and t.table_schema = c.table_schema"
                + " where c.table_schema = 'public' and t.table_type = 'BASE TABLE' and c.data_type = 'uuid'")
                .forEach(column -> {
                    String table = (String) column.get("table_name");
                    String name = (String) column.get("column_name");
                    if (count("select count(*) from \"" + table + "\" where \"" + name + "\" = ?", id) > 0) {
                        found.add(table + "." + name);
                    }
                });
        return found;
    }
}
