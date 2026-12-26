package ma.noba.regression;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.data.redis.RedisConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.GenericContainer;

import static org.assertj.core.api.Assertions.assertThat;

/** Uses its own Redis, so stopping it does not affect other tests. */
@Disabled("Enabled in PR 2.12 — P1-25")
@DirtiesContext // its Redis is gone afterwards
class RedisOutageRegressionTest extends RegressionTestSupport {

    static final GenericContainer<?> OWN_REDIS = new GenericContainer<>("redis:7").withExposedPorts(6379);

    @TestConfiguration
    static class UseOwnRedis {
        /** Replaces the connection that Spring Boot would build from the base class's Redis URL. */
        @Bean
        RedisConnectionDetails ownRedis() {
            OWN_REDIS.start();
            return new RedisConnectionDetails() {
                @Override
                public Standalone getStandalone() {
                    return Standalone.of(OWN_REDIS.getHost(), OWN_REDIS.getFirstMappedPort());
                }
            };
        }
    }

    @Test
    void loginAndProfileWorkWithoutRedis() {
        TestUser user = newUser();

        OWN_REDIS.stop();

        assertThat(tryLogin(user.email(), PASSWORD).status()).isEqualTo(200);
        assertThat(profileStatus(user.token())).isEqualTo(200);
    }
}
