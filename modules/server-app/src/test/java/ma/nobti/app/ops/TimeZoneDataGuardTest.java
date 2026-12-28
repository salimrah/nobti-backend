package ma.nobti.app.ops;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs in CI only: a developer's older Java would fail it, and just gets a warning when starting. */
@Tag("docker")
class TimeZoneDataGuardTest {

    @Test
    void javaKnowsThatMoroccoStaysOnGmt() {
        assertThat(TimeZoneDataGuard.isCurrent()).isTrue();
    }
}
