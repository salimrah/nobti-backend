package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.admin.application.dto.AdminQueueDetailView;
import ma.nobti.admin.application.dto.AdminQueueView;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.port.AdminProviderPort;
import ma.nobti.shared.domain.port.AdminQueuePort;
import ma.nobti.shared.domain.port.AdminUserDirectoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/** The live queues of all businesses. */
@Service
@RequiredArgsConstructor
public class AdminQueueService {

    private final AdminQueuePort adminQueuePort;
    private final AdminProviderPort adminProviderPort;
    private final AdminUserDirectoryPort adminUserDirectoryPort;
    private final AdminAuditService auditService;
    private final AdminActors actors;

    @Transactional(readOnly = true)
    public PagedResponse<AdminQueueView> searchQueues(String status, int page, int size) {
        PagedResponse<AdminQueuePort.QueueRow> rows = adminQueuePort.searchQueues(status, page, size);
        Map<UUID, String> names = adminProviderPort.names(
                rows.content().stream().map(AdminQueuePort.QueueRow::providerId).distinct().toList());
        return PagedResponse.of(
                rows.content().stream()
                        .map(row -> new AdminQueueView(
                                row.id(),
                                row.providerId(),
                                names.getOrDefault(row.providerId(), "Provider"),
                                row.status(),
                                row.waiting(),
                                row.serving(),
                                row.members(),
                                row.updatedAt()))
                        .toList(),
                rows.page(),
                rows.size(),
                rows.totalElements());
    }

    @Transactional(readOnly = true)
    public AdminQueueDetailView queueDetail(UUID queueId) {
        AdminQueuePort.QueueDetail detail = adminQueuePort.queueDetail(queueId)
                .orElseThrow(() -> new NoSuchElementException("Queue not found"));
        Map<UUID, String> names = adminUserDirectoryPort.displayNames(
                detail.members().stream().map(AdminQueuePort.MemberRow::clientId).distinct().toList());
        String providerName = adminProviderPort.names(List.of(detail.providerId()))
                .getOrDefault(detail.providerId(), "Provider");
        return new AdminQueueDetailView(
                detail.id(),
                detail.providerId(),
                providerName,
                detail.status(),
                detail.createdAt(),
                detail.updatedAt(),
                detail.members().stream()
                        .map(member -> new AdminQueueDetailView.Member(
                                member.id(),
                                member.clientId(),
                                names.getOrDefault(member.clientId(), "Client"),
                                member.position(),
                                member.status(),
                                member.joinedAt(),
                                member.estimatedStartTime()))
                        .toList());
    }

    @Transactional
    public void pauseQueue(UUID actorId, String actorLabel, UUID queueId) {
        changeQueueStatus(actorId, actorLabel, queueId, "QUEUE_PAUSED", "PAUSED",
                () -> adminQueuePort.pauseQueue(queueId));
    }

    @Transactional
    public void resumeQueue(UUID actorId, String actorLabel, UUID queueId) {
        changeQueueStatus(actorId, actorLabel, queueId, "QUEUE_RESUMED", "ACTIVE",
                () -> adminQueuePort.resumeQueue(queueId));
    }

    @Transactional
    public void closeQueue(UUID actorId, String actorLabel, UUID queueId) {
        changeQueueStatus(actorId, actorLabel, queueId, "QUEUE_CLOSED", "CLOSED",
                () -> adminQueuePort.closeQueue(queueId));
    }

    @Transactional
    public void advanceQueue(UUID actorId, String actorLabel, UUID queueId) {
        AdminQueuePort.QueueDetail before = adminQueuePort.queueDetail(queueId)
                .orElseThrow(() -> new NoSuchElementException("Queue not found"));
        adminQueuePort.advanceQueue(queueId);
        AdminQueuePort.QueueDetail after = adminQueuePort.queueDetail(queueId).orElse(before);
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("providerId", before.providerId().toString());
        metadata.put("previousServing", before.members().stream()
                .filter(member -> "ACTIVE".equals(member.status())).count());
        metadata.put("serving", after.members().stream()
                .filter(member -> "ACTIVE".equals(member.status())).count());
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "QUEUE_ADVANCED", "QUEUE", queueId, metadata);
    }

    private void changeQueueStatus(UUID actorId, String actorLabel, UUID queueId, String action,
                                   String newStatus, Runnable change) {
        AdminQueuePort.QueueDetail before = adminQueuePort.queueDetail(queueId)
                .orElseThrow(() -> new NoSuchElementException("Queue not found"));
        change.run();
        Map<String, Object> metadata = AuditMetadata.statusChange(before.status(), newStatus);
        metadata.put("providerId", before.providerId().toString());
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), action, "QUEUE", queueId, metadata);
    }
}
