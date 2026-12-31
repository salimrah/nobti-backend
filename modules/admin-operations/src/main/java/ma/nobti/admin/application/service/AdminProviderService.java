package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.admin.application.dto.AdminProviderDetailView;
import ma.nobti.admin.application.dto.AdminProviderDocumentView;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.port.AdminIdentityPort;
import ma.nobti.shared.domain.port.AdminProviderPort;
import ma.nobti.shared.domain.port.AdminUserDirectoryPort;
import ma.nobti.shared.domain.port.ProviderDocumentPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/** Businesses: approval, suspension and their documents. */
@Service
@RequiredArgsConstructor
public class AdminProviderService {

    private final AdminIdentityPort adminIdentityPort;
    private final AdminProviderPort adminProviderPort;
    private final AdminUserDirectoryPort adminUserDirectoryPort;
    private final AdminAuditService auditService;
    private final ProviderDocumentPort providerDocuments;
    private final AdminActors actors;

    @Transactional(readOnly = true)
    public PagedResponse<AdminProviderPort.ProviderRow> searchProviders(
            String query, String status, int page, int size) {
        return adminProviderPort.searchProviders(
                query == null ? "" : query,
                status == null ? "" : status,
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100));
    }

    @Transactional(readOnly = true)
    public List<AdminProviderPort.PendingProvider> pendingProviders() {
        return adminProviderPort.pendingProviders();
    }

    @Transactional(readOnly = true)
    public AdminProviderDetailView providerDetail(UUID providerId) {
        AdminProviderPort.ProviderDetail provider = adminProviderPort.providerDetail(providerId)
                .orElseThrow(() -> new NoSuchElementException("Provider not found"));
        String ownerName = adminUserDirectoryPort.displayNames(List.of(provider.userId()))
                .getOrDefault(provider.userId(), "Owner");
        AdminIdentityPort.UserState owner = adminIdentityPort.findUser(provider.userId()).orElse(null);
        return new AdminProviderDetailView(
                provider.id(),
                provider.userId(),
                ownerName,
                owner != null ? owner.email() : null,
                owner != null ? owner.phone() : null,
                provider.name(),
                provider.category(),
                provider.address(),
                provider.description(),
                provider.status(),
                provider.rejectionReason(),
                provider.verified(),
                provider.createdAt(),
                provider.services().stream()
                        .map(service -> new AdminProviderDetailView.Service(
                                service.id(), service.name(), service.category(),
                                service.durationMinutes(), service.price(), service.active()))
                        .toList());
    }

    @Transactional
    public void suspendProvider(UUID actorId, String actorLabel, UUID providerId) {
        changeProviderStatus(actorId, actorLabel, providerId, "PROVIDER_SUSPENDED", "INACTIVE", null);
    }

    @Transactional
    public void reactivateProvider(UUID actorId, String actorLabel, UUID providerId) {
        changeProviderStatus(actorId, actorLabel, providerId, "PROVIDER_REACTIVATED", "ACTIVE", null);
    }

    @Transactional
    public void approveProvider(UUID actorId, String actorLabel, UUID providerId) {
        changeProviderStatus(actorId, actorLabel, providerId, "PROVIDER_APPROVED", "ACTIVE", null);
    }

    @Transactional
    public void rejectProvider(UUID actorId, String actorLabel, UUID providerId, String reason) {
        changeProviderStatus(actorId, actorLabel, providerId, "PROVIDER_REJECTED", "REJECTED", reason);
    }

    private void changeProviderStatus(UUID actorId, String actorLabel, UUID providerId,
                                      String action, String newStatus, String reason) {
        AdminProviderPort.ProviderState before = adminProviderPort.findProvider(providerId)
                .orElseThrow(() -> new NoSuchElementException("Provider not found"));
        Map<String, Object> metadata = AuditMetadata.statusChange(before.status(), newStatus);
        metadata.put("name", before.name());
        if (reason != null && !reason.isBlank()) {
            metadata.put("reason", reason.strip());
        }
        switch (newStatus) {
            case "ACTIVE" -> {
                if ("PROVIDER_REACTIVATED".equals(action)) {
                    adminProviderPort.reactivateProvider(providerId);
                } else {
                    adminProviderPort.approveProvider(providerId);
                }
            }
            case "INACTIVE" -> adminProviderPort.suspendProvider(providerId);
            default -> adminProviderPort.rejectProvider(providerId, reason);
        }
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), action, "PROVIDER", providerId, metadata);
    }

    /** Rebuilds the external provider search index. */
    @Transactional
    public boolean reindexProviders(UUID actorId, String actorLabel) {
        boolean ran = adminProviderPort.reindexSearch();
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "PROVIDER_SEARCH_REINDEXED",
                "SYSTEM", null, Map.of("indexed", ran));
        return ran;
    }

    @Transactional(readOnly = true)
    public List<AdminProviderDocumentView> providerDocuments(UUID providerId) {
        String providerName = adminProviderPort.names(List.of(providerId))
                .getOrDefault(providerId, "Provider");
        return providerDocuments.list(providerId).stream()
                .map(document -> toDocumentView(document, providerName))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminProviderDocumentView> pendingDocuments() {
        List<ProviderDocumentPort.DocumentRow> rows = providerDocuments.pending();
        Map<UUID, String> names = adminProviderPort.names(
                rows.stream().map(ProviderDocumentPort.DocumentRow::providerId).distinct().toList());
        return rows.stream()
                .map(document -> toDocumentView(document,
                        names.getOrDefault(document.providerId(), "Provider")))
                .toList();
    }

    @Transactional
    public AdminProviderDocumentView reviewDocument(UUID actorId, String actorLabel, UUID documentId,
                                                    String status, String note) {
        ProviderDocumentPort.DocumentRow before = providerDocuments.find(documentId)
                .orElseThrow(() -> new NoSuchElementException("Document not found"));
        ProviderDocumentPort.DocumentRow after = providerDocuments.review(documentId, status, note, actorId);
        Map<String, Object> metadata = AuditMetadata.statusChange(before.status(), after.status());
        metadata.put("providerId", before.providerId().toString());
        metadata.put("type", before.type());
        if (note != null && !note.isBlank()) {
            metadata.put("note", note.trim());
        }
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "PROVIDER_DOCUMENT_REVIEWED",
                "PROVIDER_DOCUMENT", documentId, metadata);
        String providerName = adminProviderPort.names(List.of(after.providerId()))
                .getOrDefault(after.providerId(), "Provider");
        return toDocumentView(after, providerName);
    }

    private static AdminProviderDocumentView toDocumentView(ProviderDocumentPort.DocumentRow document,
                                                            String providerName) {
        return new AdminProviderDocumentView(
                document.id(), document.providerId(), providerName, document.type(),
                document.fileName(), document.contentType(), document.sizeBytes(), document.status(),
                document.reviewerNote(), document.createdAt(), document.reviewedAt());
    }
}
