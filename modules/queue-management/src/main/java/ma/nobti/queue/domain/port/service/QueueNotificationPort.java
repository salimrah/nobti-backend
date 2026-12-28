package ma.nobti.queue.domain.port.service;

import java.util.UUID;

/**
 * {@code reference} names the occasion, such as one visit. A repeated call for the same occasion sends nothing.
 * Failures are thrown.
 */
public interface QueueNotificationPort {

    void notifyTurnStart(UUID clientId, UUID providerId, int position, String reference);

    void notifyEstimatedWait(UUID clientId, UUID providerId, int estimatedWaitMinutes, String reference);

    /** Tells a waitlisted client that the queue is now open / has room. */
    void notifyWaitlistOpen(UUID clientId, UUID providerId, String reference);
}
