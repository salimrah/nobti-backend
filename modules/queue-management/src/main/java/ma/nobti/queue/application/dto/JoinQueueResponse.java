package ma.nobti.queue.application.dto;

import ma.nobti.queue.domain.model.QueuePriority;

import java.time.Instant;

public record JoinQueueResponse(
        String queueId,
        String memberId,
        int position,
        QueuePriority priority,
        Instant estimatedStartTime,
        int estimatedWaitMinutes,
        WaitEstimate estimate
) {}
