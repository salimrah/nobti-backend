package ma.nobti.queue.domain.port;

import java.time.Instant;
import java.util.UUID;

public interface QueueSchedulingPort {
    void rescheduleTurnReminder(UUID clientId, UUID providerId, Instant estimatedStartTime);
}
