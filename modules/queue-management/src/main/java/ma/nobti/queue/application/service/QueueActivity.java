package ma.nobti.queue.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.queue.application.dto.WaitEstimate;
import ma.nobti.queue.domain.model.LeaveReason;
import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueuePriority;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Records what happens in queues, with the situation of that moment, which nobody can work out later. */
@Component
@RequiredArgsConstructor
public class QueueActivity {

    /** Changes when the wait is estimated in another way, so that promises can be compared. */
    static final String ESTIMATOR = "rule-1";

    private final ActivityLog activity;

    void joined(Queue queue, QueueMember member, WaitEstimate promised, boolean fromWaitlist) {
        activity.record(of(ActivityName.QUEUE_JOINED, queue, member)
                .with("serviceId", member.getServiceId())
                .with("staffId", member.getEmployeeId())
                .with("partySize", member.getGroupSize())
                .with("ahead", Math.max(0, member.getPosition() - 1))
                .with("promisedMin", promised.minMinutes())
                .with("promisedMax", promised.maxMinutes())
                .with("samples", promised.sampleSize())
                .with("estimator", ESTIMATOR)
                .with("fromWaitlist", fromWaitlist));
        state(queue);
    }

    void joinRefused(UUID providerId, UUID clientId, String reason, int partySize) {
        activity.recordAnyway(ActivityEvent.of(ActivityName.QUEUE_JOIN_REFUSED, providerId, clientId, null)
                .with("reason", reason).with("partySize", partySize));
    }

    void turnStarted(Queue queue, QueueMember member) {
        activity.record(of(ActivityName.QUEUE_TURN_STARTED, queue, member)
                .with("waitedMinutes", minutes(member.getCreatedAt(), member.getActualStartTime()))
                .with("serviceId", member.getServiceId())
                .with("staffId", member.getEmployeeId()));
    }

    /** @param nextStarted false if nobody was waiting: the visit may have ended long before the button was pressed */
    void completed(Queue queue, QueueMember member, boolean nextStarted) {
        activity.record(of(ActivityName.QUEUE_COMPLETED, queue, member)
                .with("serviceMinutes", minutes(member.getActualStartTime(), member.getCompletedTime()))
                .with("serviceId", member.getServiceId())
                .with("staffId", member.getEmployeeId())
                .with("nextStarted", nextStarted));
    }

    /** @param ahead people ahead before the client was removed */
    void endedEarly(Queue queue, QueueMember member, LeaveReason reason, int ahead) {
        activity.record(of(ActivityName.QUEUE_ENDED_EARLY, queue, member)
                .with("reason", reason)
                .with("ahead", ahead)
                .with("minutesSinceJoin", minutes(member.getCreatedAt(), Instant.now()))
                .with("wasServed", member.getActualStartTime() != null));
    }

    void turnSoon(Queue queue, QueueMember member) {
        activity.record(of(ActivityName.QUEUE_TURN_SOON, queue, member)
                .with("ahead", Math.max(0, member.getPosition() - 1))
                .with("minutes", member.getEstimatedStartTime() == null ? null
                        : WaitEstimateCalculator.minutesUntil(member.getEstimatedStartTime())));
    }

    void priorityChanged(Queue queue, QueueMember member, QueuePriority from) {
        activity.record(of(ActivityName.QUEUE_PRIORITY_CHANGED, queue, member)
                .with("from", from).with("to", member.getPriority()));
    }

    /** Paused, resumed, closed or opened. */
    void statusChanged(ActivityName name, Queue queue) {
        activity.record(ActivityEvent.of(name, queue.getProviderId(), null, null)
                .with("waiting", queue.getWaitingCount()));
    }

    /** Once per change of the queue, not once per person. */
    void state(Queue queue) {
        int waiting = queue.getWaitingCount();
        activity.record(ActivityEvent.of(ActivityName.QUEUE_STATE, queue.getProviderId(), null, null)
                .with("waiting", waiting)
                .with("serving", queue.getActiveMembers().size() - waiting));
    }

    private static ActivityEvent of(ActivityName name, Queue queue, QueueMember member) {
        return ActivityEvent.of(name, queue.getProviderId(), member.getClientId(), member.getId());
    }

    /** With one decimal; null if one of them is not known. */
    static Double minutes(Instant from, Instant to) {
        return from == null || to == null ? null : Math.round(Duration.between(from, to).toMillis() / 6000.0) / 10.0;
    }
}
