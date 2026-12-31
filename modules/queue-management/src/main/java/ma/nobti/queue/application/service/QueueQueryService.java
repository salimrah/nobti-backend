package ma.nobti.queue.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.queue.application.dto.QueueMemberResponse;
import ma.nobti.queue.application.dto.QueueStatusResponse;
import ma.nobti.queue.application.dto.WaitEstimate;
import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.model.QueueStatus;
import ma.nobti.queue.domain.port.ClientDisplayNamePort;
import ma.nobti.queue.domain.port.ProviderServiceNamePort;
import ma.nobti.queue.domain.port.QueueMemberRepository;
import ma.nobti.queue.domain.port.QueueRepository;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Everything that reads a queue without changing it. */
@Service
@RequiredArgsConstructor
public class QueueQueryService {

    private final QueueRepository queueRepository;
    private final QueueMemberRepository memberRepository;
    private final ClientDisplayNamePort clientDisplayNamePort;
    private final ProviderServiceNamePort serviceNamePort;

    /** Providers whose open queue this client is in. */
    @Transactional(readOnly = true)
    public List<UUID> findOpenQueuesOf(UUID clientId) {
        return memberRepository.findByClientIdAndStatusIn(clientId, QueueMemberStatus.UNFINISHED).stream()
                .filter(member -> member.getQueue().getStatus() != QueueStatus.CLOSED)
                .map(member -> member.getQueue().getProviderId())
                .distinct()
                .toList();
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
