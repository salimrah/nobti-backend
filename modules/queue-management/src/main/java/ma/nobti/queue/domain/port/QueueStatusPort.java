package ma.nobti.queue.domain.port;

import ma.nobti.queue.domain.model.QueueStatus;

import java.util.UUID;

public interface QueueStatusPort {

    /** Tells everyone who follows the queue that it was paused, resumed or closed, so their screens update. */
    void broadcastQueueStatus(UUID providerId, QueueStatus status);
}
