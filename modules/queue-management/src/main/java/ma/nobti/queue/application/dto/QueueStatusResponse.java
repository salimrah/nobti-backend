package ma.nobti.queue.application.dto;

import ma.nobti.queue.domain.model.QueueStatus;

import java.time.Instant;

public record QueueStatusResponse(
        String queueId,
        QueueStatus status,
        int waitingCount,
        int activeCount,
        Instant nextEstimatedTime,
        WaitEstimate nextEstimate
) {}
