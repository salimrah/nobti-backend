package ma.nobti.shared.infra.ratelimit;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitInterceptorTest {

    @Test
    void theMostSpecificPrefixWins() {
        var general = new RateLimitConfig(100, 60, true);
        var queues = new RateLimitConfig(60, 60, true);
        var waitlist = new RateLimitConfig(5, 60, true);
        var limits = Map.of("default", general, "/api/v1/queues", queues, "/api/v1/queues/waitlist", waitlist);

        assertThat(RateLimitInterceptor.findMatchingConfig("/api/v1/queues/waitlist/{id}", limits)).isSameAs(waitlist);
        assertThat(RateLimitInterceptor.findMatchingConfig("/api/v1/queues/{id}", limits)).isSameAs(queues);
        assertThat(RateLimitInterceptor.findMatchingConfig("/api/v1/badges", limits)).isSameAs(general);
    }
}
