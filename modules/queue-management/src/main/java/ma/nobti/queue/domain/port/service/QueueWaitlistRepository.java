package ma.nobti.queue.domain.port.service;

import ma.nobti.queue.domain.model.QueueWaitlistEntry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QueueWaitlistRepository {

    Optional<QueueWaitlistEntry> findActiveByProviderAndClient(UUID providerId, UUID clientId);

    /** Active entries for a provider, oldest first (FIFO). */
    List<QueueWaitlistEntry> findActiveByProvider(UUID providerId);

    /** Active entries for a client. */
    List<QueueWaitlistEntry> findActiveByClient(UUID clientId);

    /** Where someone still waits to hear that the queue is open. */
    List<UUID> findProvidersWithWaiting();

    QueueWaitlistEntry save(QueueWaitlistEntry entry);
}
