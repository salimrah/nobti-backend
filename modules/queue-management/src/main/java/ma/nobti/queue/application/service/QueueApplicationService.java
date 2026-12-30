package ma.nobti.queue.application.service;

import java.util.HashMap;
import ma.nobti.queue.application.dto.JoinQueueResponse;
import ma.nobti.queue.application.dto.QueueMemberResponse;
import ma.nobti.queue.application.dto.QueueStatusResponse;
import ma.nobti.queue.application.dto.WaitEstimate;
import ma.nobti.queue.domain.event.ClientJoinedQueueEvent;
import ma.nobti.queue.domain.event.ClientLeftQueueEvent;
import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import ma.nobti.queue.domain.event.ClientTurnStartedEvent;
import ma.nobti.queue.domain.event.QueueAdvancedEvent;
import ma.nobti.queue.domain.model.LeaveReason;
import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.model.QueuePriority;
import ma.nobti.queue.domain.model.QueueStatus;
import ma.nobti.queue.domain.port.service.BusinessHoursPort;
import ma.nobti.queue.domain.port.service.ClientDisplayNamePort;
import ma.nobti.queue.domain.port.service.QueueMemberRepository;
import ma.nobti.queue.domain.port.service.QueueNotificationPort;
import ma.nobti.queue.domain.port.service.QueueRepository;
import ma.nobti.queue.domain.port.service.QueueSchedulingPort;
import ma.nobti.queue.domain.port.service.ProviderQueuePolicyPort;
import ma.nobti.queue.domain.port.service.ProviderServiceNamePort;
import ma.nobti.queue.domain.port.service.ServiceDurationEstimator;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class QueueApplicationService {

    private final QueueRepository queueRepository;
    private final QueueMemberRepository memberRepository;
    private final ServiceDurationEstimator durationEstimator;
    private final QueueNotificationPort notificationPort;
    private final EventBus eventBus;
    private final BusinessHoursPort businessHoursPort;
    private final ProviderQueuePolicyPort queuePolicy;
    private final QueueSchedulingPort queueSchedulingPort;
    private final ClientDisplayNamePort clientDisplayNamePort;
    private final ProviderServiceNamePort serviceNamePort;
    private final QueueWebSocketService queueWebSocketService;
    private final QueueWaitlistApplicationService waitlistService;
    private final QueueActivity activity;

    public QueueApplicationService(
            QueueRepository queueRepository,
            QueueMemberRepository memberRepository,
            ServiceDurationEstimator durationEstimator,
            QueueNotificationPort notificationPort,
            EventBus eventBus,
            BusinessHoursPort businessHoursPort,
            ProviderQueuePolicyPort queuePolicy,
            QueueSchedulingPort queueSchedulingPort,
            ClientDisplayNamePort clientDisplayNamePort,
            ProviderServiceNamePort serviceNamePort,
            QueueWebSocketService queueWebSocketService,
            QueueWaitlistApplicationService waitlistService,
            QueueActivity activity) {
        this.queueRepository = queueRepository;
        this.memberRepository = memberRepository;
        this.durationEstimator = durationEstimator;
        this.notificationPort = notificationPort;
        this.eventBus = eventBus;
        this.businessHoursPort = businessHoursPort;
        this.queuePolicy = queuePolicy;
        this.queueSchedulingPort = queueSchedulingPort;
        this.clientDisplayNamePort = clientDisplayNamePort;
        this.serviceNamePort = serviceNamePort;
        this.queueWebSocketService = queueWebSocketService;
        this.waitlistService = waitlistService;
        this.activity = activity;
    }

    /** Clients always join at the end of the line; only the provider can change a priority. */
    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public JoinQueueResponse joinQueue(UUID providerId, UUID clientId, String serviceId, UUID employeeId, UUID groupId, Integer groupSize) {
        int size = groupSize != null ? groupSize : 1;
        if (!businessHoursPort.isOpenNow(providerId)) {
            activity.joinRefused(providerId, clientId, "OUTSIDE_HOURS", size);
            throw new ValidationException(ErrorCode.QUEUE_CLOSED, "Provider is currently closed");
        }

        ProviderQueuePolicyPort.QueuePolicy policy = queuePolicy.policy(providerId);
        if (!policy.walkInsEnabled()) {
            activity.joinRefused(providerId, clientId, "WALK_INS_OFF", size);
            throw new ValidationException(ErrorCode.QUEUE_CLOSED, "Walk-ins are currently disabled");
        }

        if (size > policy.maxPartySize()) {
            activity.joinRefused(providerId, clientId, "PARTY_TOO_LARGE", size);
            throw new ValidationException(ErrorCode.VALIDATION_ERROR,
                    "Party size exceeds the maximum of " + policy.maxPartySize());
        }

        Duration duration = serviceId != null
                ? durationEstimator.estimate(providerId, serviceId)
                : durationEstimator.getDefaultDuration();

        // Locked as late as possible: other clients of this provider wait from here on.
        Queue queue = queueRepository.lockOrCreate(providerId);
        if (queue.getStatus() != QueueStatus.ACTIVE) {
            activity.joinRefused(providerId, clientId, "QUEUE_" + queue.getStatus(), size);
            throw new ValidationException(ErrorCode.QUEUE_CLOSED, queue.getStatus() == QueueStatus.PAUSED
                    ? "The queue is paused" : "The queue is closed");
        }
        QueueMember member = queue.addMember(clientId, duration, serviceId, employeeId, groupId, size);
        // Persist the member explicitly so its generated identifier is assigned (on this instance)
        // before the response is built. Relying on the queue cascade left member.getId() null here.
        memberRepository.save(member);
        queueRepository.save(queue);

        // If the client was on the waitlist, they've now converted to a real queue member.
        boolean fromWaitlist = waitlistService.markConverted(providerId, clientId);

        int waitMinutes = (int) Duration.between(Instant.now(), member.getEstimatedStartTime()).toMinutes();

        eventBus.publish(new ClientJoinedQueueEvent(providerId, clientId, queue.getId(), member.getPosition(), member.getEstimatedStartTime()));

        WaitEstimate estimate = WaitEstimateCalculator.forMember(
                Math.max(0, waitMinutes), memberRepository.countMeasuredVisits(queue.getId()), Math.max(0, member.getPosition() - 1));
        activity.joined(queue, member, estimate, fromWaitlist);

        return new JoinQueueResponse(
                queue.getId().toString(),
                member.getId().toString(),
                member.getPosition(),
                member.getPriority(),
                member.getEstimatedStartTime(),
                waitMinutes,
                estimate
        );
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void leaveQueue(UUID providerId, UUID clientId) {
        leaveQueue(providerId, clientId, LeaveReason.LEFT);
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void leaveQueue(UUID providerId, UUID clientId, LeaveReason reason) {
        Queue queue = queueRepository.lockByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));

        QueueMember member = queue.findMemberByClient(clientId)
                .orElseThrow(() -> new NotFoundException("Queue member not found", ""));

        int ahead = ahead(member);
        Optional<QueueMember> promoted = queue.removeMember(member.getId());
        queueRepository.save(queue);

        rescheduleReminders(queue);

        eventBus.publish(new ClientLeftQueueEvent(providerId, clientId, queue.getId()));
        activity.endedEarly(queue, member, reason, ahead);
        // Auto-fill: if the client who left was being served, notify whoever was promoted.
        promoted.ifPresent(p -> startTurn(queue, p));
        activity.state(queue);
    }

    private void startTurn(Queue queue, QueueMember member) {
        eventBus.publish(new ClientTurnStartedEvent(queue.getProviderId(), member.getClientId(), queue.getId()));
        activity.turnStarted(queue, member);
    }

    private static int ahead(QueueMember member) {
        return Math.max(0, member.getPosition() - 1);
    }

    /**
     * Provider marks a waiting client as a no-show (they never turned up): the client is removed and
     * the next waiting client is automatically promoted and notified.
     */
    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void markNoShow(UUID providerId, UUID memberId) {
        Queue queue = queueRepository.lockByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));

        QueueMember member = queue.getMembers().stream()
                .filter(m -> m.getId().equals(memberId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Queue member not found", ""));
        UUID clientId = member.getClientId();

        int ahead = ahead(member);
        Optional<QueueMember> promoted = queue.removeMember(memberId);
        queueRepository.save(queue);

        eventBus.publish(new ClientLeftQueueEvent(providerId, clientId, queue.getId()));
        activity.endedEarly(queue, member, LeaveReason.NO_SHOW, ahead);
        promoted.ifPresent(p -> startTurn(queue, p));
        activity.state(queue);
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void changePriority(UUID providerId, UUID memberId, QueuePriority priority) {
        if (!queuePolicy.policy(providerId).priorityEnabled()) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Turn on the priority queue first");
        }
        Queue queue = queueRepository.lockByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));
        QueueMember member = queue.findMember(memberId)
                .orElseThrow(() -> new NotFoundException("Queue member not found", ""));
        QueuePriority before = member.getPriority();
        queue.changePriority(memberId, priority);
        queueRepository.save(queue);
        activity.priorityChanged(queue, member, before);
        rescheduleReminders(queue);
        eventBus.publish(new QueueAdvancedEvent(providerId, queue.getId()));
    }

    /** Marks a waiting client as notified; false if they were called, left or notified in the meantime. */
    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public boolean markNotified(UUID providerId, UUID memberId) {
        return queueRepository.lockByProviderId(providerId)
                .flatMap(queue -> queue.findMember(memberId))
                .filter(member -> member.getStatus() == QueueMemberStatus.WAITING)
                .map(member -> {
                    member.notifyClient();
                    activity.turnSoon(member.getQueue(), member);
                    return true;
                })
                .orElse(false);
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public int cancelMembersOlderThan(UUID providerId, Instant cutoff) {
        return queueRepository.lockByProviderId(providerId)
                .map(queue -> {
                    List<QueueMember> cancelled = queue.cancelMembersOlderThan(cutoff);
                    if (!cancelled.isEmpty()) {
                        LeaveReason reason = queue.getStatus() == QueueStatus.CLOSED
                                ? LeaveReason.CLOSED : LeaveReason.ABANDONED;
                        cancelled.forEach(member -> activity.endedEarly(queue, member, reason, ahead(member)));
                        activity.state(queue);
                        eventBus.publish(new QueueAdvancedEvent(providerId, queue.getId()));
                    }
                    return cancelled.size();
                })
                .orElse(0);
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void advanceQueue(UUID providerId) {
        Queue queue = queueRepository.lockByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));

        QueueMember completed = queue.getMembers().stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.ACTIVE)
                .findFirst()
                .orElse(null);

        queue.advanceToNext();
        queueRepository.save(queue);

        boolean nextStarted = queue.getActiveMembers().stream().anyMatch(m -> m.getStatus() == QueueMemberStatus.ACTIVE);
        if (completed != null) {
            activity.completed(queue, completed, nextStarted);
            eventBus.publish(new ClientServiceCompletedEvent(
                    providerId, completed.getClientId(), queue.getId(), completed.getServiceId()));
        }
        eventBus.publish(new QueueAdvancedEvent(providerId, queue.getId()));

        rescheduleReminders(queue);

        QueueMember next = queue.getActiveMembers().stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.ACTIVE)
                .findFirst()
                .orElse(null);

        if (next != null) {
            startTurn(queue, next);
        }
        activity.state(queue);
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void pauseQueue(UUID providerId) {
        Queue queue = queueRepository.lockByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));
        if (queue.getStatus() != QueueStatus.PAUSED) {
            activity.statusChanged(ActivityName.QUEUE_PAUSED, queue);
        }
        queue.pause();
        queueRepository.save(queue);
        queueWebSocketService.broadcastQueueStatus(providerId, queue.getStatus());
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void resumeQueue(UUID providerId) {
        Queue queue = queueRepository.lockOrCreate(providerId);
        // A closed queue must be recoverable, otherwise providers cannot reopen for the day.
        if (queue.getStatus() == QueueStatus.PAUSED || queue.getStatus() == QueueStatus.CLOSED) {
            activity.statusChanged(queue.getStatus() == QueueStatus.PAUSED
                    ? ActivityName.QUEUE_RESUMED : ActivityName.QUEUE_OPENED, queue);
            queue.resume();
        }
        queueRepository.save(queue);
        queueWebSocketService.broadcastQueueStatus(providerId, queue.getStatus());
        // Opening the queue is the moment to notify everyone waiting on the waitlist.
        waitlistService.notifyWaitlist(providerId, 20);
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void closeQueueIfPresent(UUID providerId) {
        if (queueRepository.findByProviderId(providerId).isPresent()) {
            closeQueue(providerId);
        }
    }

    /** Providers whose open queue this client is in. */
    @Transactional(readOnly = true)
    public List<UUID> findOpenQueuesOf(UUID clientId) {
        return memberRepository.findByClientIdAndStatusIn(clientId, QueueMemberStatus.UNFINISHED).stream()
                .filter(member -> member.getQueue().getStatus() != QueueStatus.CLOSED)
                .map(member -> member.getQueue().getProviderId())
                .distinct()
                .toList();
    }

    @Transactional
    @CacheEvict(value = "queueStatus", key = "#providerId")
    public void closeQueue(UUID providerId) {
        Queue queue = queueRepository.lockByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));
        if (queue.getStatus() != QueueStatus.CLOSED) {
            activity.statusChanged(ActivityName.QUEUE_CLOSED, queue);
        }
        queue.close();
        queueRepository.save(queue);
        queueWebSocketService.broadcastQueueStatus(providerId, queue.getStatus());
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "queueStatus", key = "#providerId")
    public QueueStatusResponse getQueueStatus(UUID providerId) {
        Queue queue = queueRepository.findByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));

        var activeMembers = queue.getActiveMembers();
        int waitingCount = (int) activeMembers.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.WAITING || m.getStatus() == QueueMemberStatus.NOTIFIED)
                .count();
        int activeCount = (int) activeMembers.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.ACTIVE)
                .count();

        Instant nextEstimated = activeMembers.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.WAITING)
                .findFirst()
                .map(QueueMember::getEstimatedStartTime)
                .orElse(null);

        WaitEstimate nextEstimate = activeMembers.stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.WAITING)
                .findFirst()
                .map(m -> WaitEstimateCalculator.forMember(
                        Math.max(0, (int) Duration.between(Instant.now(), m.getEstimatedStartTime()).toMinutes()),
                        memberRepository.countMeasuredVisits(queue.getId()),
                        Math.max(0, m.getPosition() - 1)))
                .orElse(null);

        return new QueueStatusResponse(
                queue.getId().toString(),
                queue.getStatus(),
                waitingCount,
                activeCount,
                nextEstimated,
                nextEstimate
        );
    }

    @Transactional(readOnly = true)
    public List<QueueMemberResponse> getQueueMembers(UUID providerId) {
        Queue queue = queueRepository.findByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));

        List<QueueMember> active = queue.getActiveMembers();
        Map<UUID, String> names = clientNames(active);
        Map<UUID, Integer> samples = new HashMap<>();
        return active.stream()
                .map(m -> toResponse(m, names.get(m.getClientId()), samples))
                .toList();
    }

    @Transactional(readOnly = true)
    public PagedResponse<QueueMemberResponse> getQueueMembers(UUID providerId, Pageable pageable) {
        Queue queue = queueRepository.findByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));

        // Only active members (waiting/notified/serving) belong in the live queue view.
        Page<QueueMember> page = memberRepository.findByQueueIdAndStatusIn(
                queue.getId(),
                QueueMemberStatus.UNFINISHED,
                pageable);
        Map<UUID, String> names = clientNames(page.getContent());
        Map<UUID, Integer> samples = new HashMap<>();
        Page<QueueMemberResponse> mapped = page.map(m -> toResponse(m, names.get(m.getClientId()), samples));
        return PagedResponse.of(mapped.getContent(), mapped.getNumber(), mapped.getSize(), mapped.getTotalElements());
    }

    @Transactional(readOnly = true)
    public QueueMemberResponse getMyQueuePosition(UUID providerId, UUID clientId) {
        Queue queue = queueRepository.findByProviderId(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active queue for provider"));

        QueueMember member = queue.findMemberByClient(clientId)
                .orElseThrow(() -> new NotFoundException("Not in queue", ""));

        return toResponse(member, clientDisplayNamePort.findDisplayNames(Set.of(clientId)).get(clientId), new HashMap<>());
    }

    @Transactional(readOnly = true)
    public List<QueueMemberResponse> getMyQueuesToday(UUID clientId) {
        List<QueueMember> members = memberRepository.findByClientIdAndCreatedAtAfter(
                clientId, Instant.now().minus(Duration.ofDays(1)));
        Map<UUID, String> names = clientNames(members);
        Map<UUID, Integer> samples = new HashMap<>();
        return members.stream()
                .map(m -> toResponse(m, names.get(m.getClientId()), samples))
                .toList();
    }

    private void rescheduleReminders(Queue queue) {
        queue.getActiveMembers().stream()
                .filter(m -> m.getStatus() == QueueMemberStatus.WAITING)
                .forEach(m -> queueSchedulingPort.rescheduleTurnReminder(
                        m.getClientId(), queue.getProviderId(), m.getEstimatedStartTime()));
    }

    private Map<UUID, String> clientNames(Collection<QueueMember> members) {
        Set<UUID> ids = members.stream().map(QueueMember::getClientId).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return clientDisplayNamePort.findDisplayNames(ids);
    }

    /** @param samples caches the number of measured visits per queue for one list */
    private QueueMemberResponse toResponse(QueueMember member, String clientName, Map<UUID, Integer> samples) {
        int waitMinutes = (int) Duration.between(Instant.now(), member.getEstimatedStartTime()).toMinutes();
        double actualDuration = member.getActualDuration() != null
                ? member.getActualDuration().toMinutes()
                : 0.0;
        Queue queue = member.getQueue();
        String providerId = queue != null ? queue.getProviderId().toString() : null;
        int queueSize = queue != null ? queue.getActiveMembers().size() : 0;
        WaitEstimate estimate = WaitEstimateCalculator.forMember(
                Math.max(0, waitMinutes),
                queue != null ? samples.computeIfAbsent(queue.getId(), memberRepository::countMeasuredVisits) : 0,
                Math.max(0, member.getPosition() - 1));
        String serviceName = serviceNamePort.findServiceName(member.getServiceId()).orElse(null);
        return new QueueMemberResponse(
                member.getId().toString(),
                member.getClientId().toString(),
                clientName,
                member.getServiceId(),
                serviceName,
                member.getEmployeeId() != null ? member.getEmployeeId().toString() : null,
                member.getPosition(),
                member.getStatus(),
                member.getPriority(),
                member.getEstimatedStartTime(),
                member.getActualStartTime(),
                actualDuration,
                Math.max(0, waitMinutes),
                member.getGroupId() != null ? member.getGroupId().toString() : null,
                member.getGroupSize(),
                providerId,
                queueSize,
                estimate
        );
    }
}
