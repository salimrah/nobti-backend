package ma.noba.regression;

import ma.noba.identity.infra.UserPurgeJob;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class AccountDeletionRegressionTest extends RegressionTestSupport {

    @Autowired UserPurgeJob purgeJob;

    @Test
    @Disabled("Enabled in PR 1.10 — P0-08")
    void deletedAccountIsMarkedDeletedAndCannotBeUsed() {
        TestUser user = newUser();

        assertThat(call("DELETE", "/api/v1/users/me", user.token(), null).status()).isEqualTo(204);

        assertThat(count("select count(*) from users where id = ? and deleted_at is not null", user.id())).isOne();
        assertThat(profileStatus(user.token())).isEqualTo(401);
        assertThat(tryLogin(user.email(), PASSWORD).isSuccess()).isFalse();
        assertThat(refresh(user.refreshToken()).isSuccess()).isFalse();
    }

    @Test
    @Disabled("Enabled in PR 1.10 — P0-08")
    void purgeRemovesAUserWhoHasSessions() {
        TestUser user = newUser();
        jdbc.update("update users set status = 'DELETED', deleted_at = now() - interval '40 days' where id = ?",
                user.id());

        purgeJob.purgeDeletedUsers();

        assertThat(count("select count(*) from refresh_tokens where user_id = ?", user.id())).isZero();
        assertThat(tryLogin(user.email(), PASSWORD).isSuccess()).isFalse();
    }
}
