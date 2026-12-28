package ma.nobti.regression;

import ma.nobti.identity.domain.model.OtpChallenge;
import ma.nobti.identity.domain.repository.OtpChallengeRepository;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.redis.RedisConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.GenericContainer;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Uses its own Redis, so stopping it does not affect other tests. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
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

    @Autowired OtpChallengeRepository challenges;

    @Test
    @Order(1)
    void aRedisThatDoesNotAnswerOnlySlowsDownTheFirstRequests() {
        TestUser user = newUser();
        var docker = OWN_REDIS.getDockerClient();

        docker.pauseContainerCmd(OWN_REDIS.getContainerId()).exec();
        try {
            assertThat(tryLogin(user.email(), PASSWORD).status()).isEqualTo(200);
            assertThat(profileStatus(user.token())).isEqualTo(200);

            long start = System.nanoTime();
            assertThat(tryLogin(user.email(), PASSWORD).status()).isEqualTo(200);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
        } finally {
            docker.unpauseContainerCmd(OWN_REDIS.getContainerId()).exec();
        }
    }

    @Test
    @Order(2)
    void theApplicationWorksWithoutRedis() {
        TestUser user = newUser();
        TestUser loggedOut = newUser();
        created(call("POST", "/api/v1/auth/logout", loggedOut.token(), Map.of("refreshToken", loggedOut.refreshToken())));
        TestProvider provider = newProvider();

        OWN_REDIS.stop();

        assertThat(tryLogin(user.email(), PASSWORD).status()).isEqualTo(200);
        assertThat(profileStatus(user.token())).isEqualTo(200);
        assertThat(profileStatus(loggedOut.token())).as("logged out before the outage").isEqualTo(401);
        assertThat(call("GET", "/api/v1/providers?size=5", null, null).status()).isEqualTo(200);
        assertThat(call("GET", "/api/v1/providers/" + provider.id(), null, null).status()).isEqualTo(200);
        created(call("POST", "/api/v1/queues/providers/" + provider.id() + "/join", user.token(), null));
        assertThat(call("GET", "/api/v1/queues/providers/" + provider.id() + "/status", null, null).status())
                .isEqualTo(200);

        TestUser duringOutage = newUser();
        created(call("POST", "/api/v1/auth/logout", duringOutage.token(),
                Map.of("refreshToken", duringOutage.refreshToken())));
        assertThat(profileStatus(duringOutage.token())).as("logged out during the outage").isEqualTo(401);
    }

    @Test
    @Order(3)
    void loginProtectionStaysOnWithoutRedis() {
        OWN_REDIS.stop();
        TestUser user = newUser();

        for (int i = 0; i < 5; i++) {
            assertThat(tryLogin(user.email(), "wrong-password").isSuccess()).isFalse();
        }
        assertThat(tryLogin(user.email(), PASSWORD).isSuccess()).as("locked after five wrong passwords").isFalse();

        var challenge = OtpChallenge.builder().id(UUID.randomUUID().toString()).target("a@example.com")
                .maxAttempts(5).build();
        challenges.save(challenge, Duration.ofMinutes(5));
        assertThat(challenges.find(challenge.getId())).isPresent();
        assertThat(challenges.incrementAttempts(challenge.getId(), Duration.ofMinutes(5))).isEqualTo(1);
        assertThat(challenges.incrementAttempts(challenge.getId(), Duration.ofMinutes(5))).isEqualTo(2);
        assertThat(challenges.delete(challenge.getId())).isTrue();
        assertThat(challenges.find(challenge.getId())).isEmpty();
    }

    @Test
    @Order(4)
    void requestsThatMustNotRunTwiceAreRefusedWithoutRedis() {
        OWN_REDIS.stop();

        assertThat(call("POST", "/api/v1/referrals/create", newUser().token(), null,
                "Idempotency-Key", UUID.randomUUID().toString()).status()).isEqualTo(503);
    }
}
