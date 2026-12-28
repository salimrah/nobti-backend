package ma.nobti;

import ma.nobti.shared.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

/**
 * Boots the full application context against the Testcontainers-provided PostgreSQL/Redis.
 * Previously this test hardcoded {@code localhost} datasource/redis URLs (the dev docker-compose
 * services), so it only passed when those happened to be running locally.
 */
class NobtiBackendApplicationTests extends AbstractIntegrationTest {

    @Test
    void contextLoads() {
    }
}
