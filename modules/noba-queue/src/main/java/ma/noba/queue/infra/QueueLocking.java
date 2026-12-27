package ma.noba.queue.infra;

import ma.noba.queue.domain.model.Queue;

import java.util.Optional;
import java.util.UUID;

interface QueueLocking {

    Optional<Queue> lockByProviderId(UUID providerId);

    Queue lockOrCreate(UUID providerId);
}
