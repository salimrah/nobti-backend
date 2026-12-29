package ma.nobti.activity;

import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.infra.event.task.EventTasks;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActivityEventTest {

    private final ActivityEvent paused = ActivityEvent.of(ActivityName.QUEUE_PAUSED, UUID.randomUUID(), null, null);

    @Test
    void anUnknownFieldFailsInTests() {
        assertThatThrownBy(() -> paused.with("clientName", "Amine")).isInstanceOf(AssertionError.class)
                .hasMessageContaining("clientName");
    }

    @Test
    void emptyValuesAreLeftOut() {
        assertThat(paused.with("waiting", null).props()).isEmpty();
    }

    @Test
    void survivesTheWayThroughATask() {
        ActivityEvent event = paused.with("waiting", 3);

        assertThat(EventTasks.fromJson(EventTasks.toJson(event), ActivityEvent.class)).isEqualTo(event);
    }

    @Test
    void codesAreUniqueAndCanBeFound() {
        assertThat(Arrays.stream(ActivityName.values()).map(ActivityName::code)).doesNotHaveDuplicates()
                .allMatch(code -> code.matches("[a-z]+\\.[a-z_]+"))
                .allMatch(code -> ActivityName.of(code).orElseThrow().code().equals(code));
    }
}
