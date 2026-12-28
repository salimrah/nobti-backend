package ma.nobti.queue.domain.port.service;

import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QueueRepository {

    Queue save(Queue queue);

    Optional<Queue> findById(UUID id);

    Optional<Queue> findByProviderId(UUID providerId);

    /**
     * Loads the queue under a lock that lasts until the transaction ends. Every change to a queue or its
     * members must start here, so that changes happen one after the other.
     */
    Optional<Queue> lockByProviderId(UUID providerId);

    /** Like {@link #lockByProviderId}, but opens a queue if the provider has none yet. */
    Queue lockOrCreate(UUID providerId);

    long countByStatusIn(List<QueueStatus> statuses);

    long countAllMembers();

    Page<Queue> findByStatusOrderByUpdatedAtDesc(QueueStatus status, Pageable pageable);

    Page<Queue> findAllByOrderByUpdatedAtDesc(Pageable pageable);
}
