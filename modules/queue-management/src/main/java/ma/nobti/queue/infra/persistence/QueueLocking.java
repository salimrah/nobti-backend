package ma.nobti.queue.infra.persistence;

import ma.nobti.queue.domain.model.Queue;

import java.util.Optional;
import java.util.UUID;

interface QueueLocking {

    Optional<Queue> lockByProviderId(UUID providerId);

    Queue lockOrCreate(UUID providerId);
}
