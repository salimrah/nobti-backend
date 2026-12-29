package ma.nobti.activity.domain;

import ma.nobti.shared.domain.activity.ActivityName;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** How long a queue took nobody, because it was paused or closed by hand. */
public final class PausedTime {

    private PausedTime() {
    }

    /**
     * @param before  the last change before the period, or null
     * @param changes the changes during the period, in order
     */
    public static int minutes(ActivityName before, List<RecordedEvent> changes, Instant from, Instant to) {
        Duration stopped = Duration.ZERO;
        Instant since = stops(before) ? from : null;
        for (RecordedEvent change : changes) {
            if (stops(change.name())) {
                since = since == null ? change.occurredAt() : since;
            } else if (since != null) {
                stopped = stopped.plus(Duration.between(since, change.occurredAt()));
                since = null;
            }
        }
        if (since != null) {
            stopped = stopped.plus(Duration.between(since, to));
        }
        return (int) stopped.toMinutes();
    }

    private static boolean stops(ActivityName name) {
        return name == ActivityName.QUEUE_PAUSED || name == ActivityName.QUEUE_CLOSED;
    }
}
