package ma.nobti.admin.application.service;

import ma.nobti.shared.domain.Brand;
import ma.nobti.admin.application.dto.AdminAccountView;
import ma.nobti.admin.application.dto.AdminApiKeyView;
import ma.nobti.admin.application.dto.BulkActionResult;
import ma.nobti.admin.application.dto.BulkUserActionRequest;
import ma.nobti.admin.application.dto.CreateApiKeyRequest;
import ma.nobti.admin.application.dto.CreatedApiKeyResponse;
import ma.nobti.admin.application.dto.AdminAuditResponse;
import ma.nobti.admin.application.dto.CreateAdminRequest;
import ma.nobti.admin.application.dto.AdminPayoutView;
import ma.nobti.admin.application.dto.AdminProviderDetailView;
import ma.nobti.admin.application.dto.AdminProviderDocumentView;
import ma.nobti.admin.application.dto.AdminTransactionDetailView;
import ma.nobti.admin.application.dto.AdminTransactionView;
import ma.nobti.admin.application.dto.AdminQueueDetailView;
import ma.nobti.admin.application.dto.AdminQueueView;
import ma.nobti.admin.application.dto.AdminStatsResponse;
import ma.nobti.admin.application.dto.AdminUserDetailView;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.model.UserStatus;
import ma.nobti.shared.domain.port.AdminIdentityPort;
import ma.nobti.shared.domain.port.AdminInsightsPort;
import ma.nobti.shared.domain.port.AdminPaymentPort;
import ma.nobti.shared.domain.port.AdminQueuePort;
import ma.nobti.shared.domain.port.AdminRolePort;
import ma.nobti.shared.domain.port.AdminUserDirectoryPort;
import ma.nobti.shared.domain.port.AdminProviderPort;
import ma.nobti.shared.domain.port.ProviderDocumentPort;
import ma.nobti.shared.domain.model.ApiKey;
import ma.nobti.shared.domain.port.service.ApiKeyRepository;
import ma.nobti.shared.domain.port.AdminUserPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class AdminService {

    private final AdminIdentityPort adminIdentityPort;
    private final AdminQueuePort adminQueuePort;
    private final AdminUserPort adminUserPort;
    private final AdminProviderPort adminProviderPort;
    private final AdminUserDirectoryPort adminUserDirectoryPort;
    private final AdminAuditService auditService;
    private final AdminPaymentPort adminPaymentPort;
    private final AdminRolePort adminRolePort;
    private final AdminInsightsPort adminInsightsPort;
    private final ProviderDocumentPort providerDocuments;
    private final ApiKeyRepository apiKeys;
    private final Brand brand;
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    public AdminService(AdminIdentityPort adminIdentityPort, AdminQueuePort adminQueuePort,
                        AdminUserPort adminUserPort, AdminProviderPort adminProviderPort,
                        AdminUserDirectoryPort adminUserDirectoryPort, AdminAuditService auditService,
                        AdminPaymentPort adminPaymentPort, AdminRolePort adminRolePort,
                        AdminInsightsPort adminInsightsPort,
                        ProviderDocumentPort providerDocuments,
                        ApiKeyRepository apiKeys, Brand brand) {
        this.brand = brand;
        this.adminIdentityPort = adminIdentityPort;
        this.adminQueuePort = adminQueuePort;
        this.adminUserPort = adminUserPort;
        this.adminProviderPort = adminProviderPort;
        this.adminUserDirectoryPort = adminUserDirectoryPort;
        this.auditService = auditService;
        this.adminPaymentPort = adminPaymentPort;
        this.adminRolePort = adminRolePort;
        this.adminInsightsPort = adminInsightsPort;
        this.providerDocuments = providerDocuments;
        this.apiKeys = apiKeys;
    }

    @Transactional(readOnly = true)
    public AdminStatsResponse getStats() {
        return new AdminStatsResponse(
                adminIdentityPort.countUsers(),
                adminIdentityPort.countActiveUsers(),
                adminIdentityPort.countSuspendedUsers(),
                adminUserPort.countProviders(),
                adminProviderPort.countPendingProviders(),
                adminQueuePort.countActiveQueues(),
                adminQueuePort.countTotalQueueMembers()
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminUserDirectoryPort.UserRow> searchUsers(
            String query, String status, String role, int page, int size) {
        UserStatus parsed = parseStatus(status);
        return adminUserDirectoryPort.searchUsers(
                query == null ? "" : query,
                parsed,
                role == null ? "" : role,
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100));
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminProviderPort.ProviderRow> searchProviders(
            String query, String status, int page, int size) {
        return adminProviderPort.searchProviders(
                query == null ? "" : query,
                status == null ? "" : status,
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100));
    }

    private static UserStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return UserStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Transactional
    public void suspendUser(UUID actorId, String actorLabel, UUID userId, String reason) {
        // Nobody could undo it when the only administrator does this.
        if (actorId.equals(userId)) {
            throw new IllegalArgumentException("You cannot suspend your own account");
        }
        String previous = adminIdentityPort.findUser(userId).map(AdminIdentityPort.UserState::status).orElse(null);
        adminIdentityPort.suspendUser(userId);
        Map<String, Object> metadata = statusChange(previous, "DISABLED");
        if (reason != null && !reason.isBlank()) {
            metadata.put("reason", reason.trim());
        }
        auditService.record(actorId, resolveActor(actorId, actorLabel), "USER_SUSPENDED", "USER", userId, metadata);
    }

    @Transactional
    public void activateUser(UUID actorId, String actorLabel, UUID userId) {
        String previous = adminIdentityPort.findUser(userId).map(AdminIdentityPort.UserState::status).orElse(null);
        adminIdentityPort.activateUser(userId);
        auditService.record(actorId, resolveActor(actorId, actorLabel), "USER_ACTIVATED", "USER", userId,
                statusChange(previous, "ACTIVE"));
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
        Map<String, Object> metadata = statusChange(before.status(), newStatus);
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
        auditService.record(actorId, resolveActor(actorId, actorLabel), action, "PROVIDER", providerId, metadata);
    }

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
        auditService.record(actorId, resolveActor(actorId, actorLabel), "QUEUE_ADVANCED", "QUEUE", queueId, metadata);
    }

    private void changeQueueStatus(UUID actorId, String actorLabel, UUID queueId, String action,
                                   String newStatus, Runnable change) {
        AdminQueuePort.QueueDetail before = adminQueuePort.queueDetail(queueId)
                .orElseThrow(() -> new NoSuchElementException("Queue not found"));
        change.run();
        Map<String, Object> metadata = statusChange(before.status(), newStatus);
        metadata.put("providerId", before.providerId().toString());
        auditService.record(actorId, resolveActor(actorId, actorLabel), action, "QUEUE", queueId, metadata);
    }

    /** Every account that currently holds the ADMIN role. */
    @Transactional(readOnly = true)
    public List<AdminAccountView> listAdmins() {
        List<UUID> ids = List.copyOf(adminRolePort.userIdsWithRole("ADMIN"));
        Map<UUID, String> names = adminUserDirectoryPort.displayNames(ids);
        return ids.stream()
                .map(id -> adminIdentityPort.findUser(id)
                        .map(user -> new AdminAccountView(
                                user.id(),
                                names.getOrDefault(id, user.email() != null ? user.email() : "Admin"),
                                user.email(),
                                user.status(),
                                user.createdAt()))
                        .orElse(null))
                .filter(java.util.Objects::nonNull)
                .sorted(java.util.Comparator.comparing(AdminAccountView::createdAt,
                        java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())))
                .toList();
    }

    /** Provisions an operations account and grants the ADMIN role. */
    @Transactional
    public AdminAccountView createAdmin(UUID actorId, String actorLabel, CreateAdminRequest request) {
        UUID userId = adminIdentityPort.createAdmin(
                request.email(), request.password(), request.firstName(), request.lastName());
        java.util.Set<String> roles = new java.util.LinkedHashSet<>(adminRolePort.rolesOf(userId));
        roles.add("USER");
        roles.add("ADMIN");
        adminRolePort.replaceRoles(userId, roles);
        auditService.record(actorId, resolveActor(actorId, actorLabel), "ADMIN_CREATED", "USER", userId,
                Map.of("email", request.email()));
        return adminIdentityPort.findUser(userId)
                .map(user -> new AdminAccountView(user.id(), request.email(), user.email(),
                        user.status(), user.createdAt()))
                .orElseThrow(() -> new IllegalStateException("Created account not found"));
    }

    /**
     * Removes the ADMIN role from an account and revokes its sessions. Guards against self-lockout
     * and against removing the last administrator.
     */
    @Transactional
    public void revokeAdmin(UUID actorId, String actorLabel, UUID userId) {
        if (actorId.equals(userId)) {
            throw new IllegalArgumentException("You cannot revoke your own administrator access");
        }
        java.util.Set<String> before = new java.util.LinkedHashSet<>(adminRolePort.rolesOf(userId));
        if (!before.contains("ADMIN")) {
            throw new IllegalArgumentException("This account is not an administrator");
        }
        if (adminRolePort.countAdmins() <= 1) {
            throw new IllegalArgumentException("The last administrator cannot be removed");
        }
        before.remove("ADMIN");
        before.add("USER");
        adminRolePort.replaceRoles(userId, before);
        adminIdentityPort.revokeSessions(userId);
        auditService.record(actorId, resolveActor(actorId, actorLabel), "ADMIN_REVOKED", "USER", userId,
                Map.of("roles", before));
    }

    @Transactional(readOnly = true)
    public AdminUserDetailView userDetail(UUID userId) {
        AdminIdentityPort.UserState user = adminIdentityPort.findUser(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        String name = adminUserDirectoryPort.displayNames(List.of(userId))
                .getOrDefault(userId, user.email() != null ? user.email() : "User");
        return new AdminUserDetailView(
                user.id(), name, user.email(), user.phone(), user.status(),
                adminRolePort.rolesOf(userId), user.createdAt());
    }

    /**
     * Replaces a user's roles. Guards: an admin cannot edit their own roles (no self-lockout), and
     * the last remaining administrator cannot be demoted.
     */
    @Transactional
    public AdminUserDetailView updateRoles(UUID actorId, String actorLabel, UUID userId, java.util.Set<String> roles) {
        if (actorId.equals(userId)) {
            throw new IllegalArgumentException("You cannot change your own roles");
        }
        AdminIdentityPort.UserState user = adminIdentityPort.findUser(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        java.util.Set<String> before = adminRolePort.rolesOf(userId);
        java.util.Set<String> next = new java.util.LinkedHashSet<>();
        if (roles != null) {
            roles.stream()
                    .filter(java.util.Objects::nonNull)
                    .map(value -> value.trim().toUpperCase(java.util.Locale.ROOT))
                    .filter(adminRolePort.assignableRoles()::contains)
                    .forEach(next::add);
        }
        // Every account keeps the base role.
        next.add("USER");
        if (before.contains("ADMIN") && !next.contains("ADMIN") && adminRolePort.countAdmins() <= 1) {
            throw new IllegalArgumentException("The last administrator cannot be demoted");
        }
        adminRolePort.replaceRoles(userId, next);
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("before", before);
        metadata.put("after", next);
        metadata.put("name", user.email());
        auditService.record(actorId, resolveActor(actorId, actorLabel), "USER_ROLES_CHANGED",
                "USER", userId, metadata);
        return userDetail(userId);
    }

    @Transactional(readOnly = true)
    public String exportUsers(String query, String status, String role) {
        PagedResponse<AdminUserDirectoryPort.UserRow> rows = adminUserDirectoryPort.searchUsers(
                query == null ? "" : query,
                status == null || status.isBlank() ? null : ma.nobti.shared.domain.model.UserStatus.valueOf(status.toUpperCase()),
                role == null ? "" : role,
                0, 5000);
        StringBuilder csv = new StringBuilder("id,first_name,last_name,email,phone,status,roles,created_at\n");
        for (AdminUserDirectoryPort.UserRow row : rows.content()) {
            csv.append(csvRow(row.id(), row.firstName(), row.lastName(), row.email(), row.phone(),
                    row.status(), String.join("|", row.roles()), row.createdAt())).append('\n');
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public String exportTransactions(String status) {
        PagedResponse<AdminPaymentPort.TransactionRow> rows =
                adminPaymentPort.searchTransactions(status == null ? "" : status, 0, 5000);
        StringBuilder csv = new StringBuilder(
                "id,user_id,provider_id,amount,fee,net,currency,status,payment_intent,created_at,completed_at\n");
        for (AdminPaymentPort.TransactionRow row : rows.content()) {
            csv.append(csvRow(row.id(), row.userId(), row.providerId(), row.amount(), row.fee(),
                    row.netAmount(), row.currency(), row.status(), row.paymentIntentId(),
                    row.createdAt(), row.completedAt())).append('\n');
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public String exportPayouts(String status) {
        PagedResponse<AdminPaymentPort.PayoutRow> rows =
                adminPaymentPort.searchPayouts(status == null ? "" : status, 0, 5000);
        StringBuilder csv = new StringBuilder("id,provider_id,amount,currency,status,transfer_id,created_at,paid_at\n");
        for (AdminPaymentPort.PayoutRow row : rows.content()) {
            csv.append(csvRow(row.id(), row.providerId(), row.amount(), row.currency(), row.status(),
                    row.transferId(), row.createdAt(), row.paidAt())).append('\n');
        }
        return csv.toString();
    }

    private static String csvRow(Object... values) {
        StringBuilder row = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) row.append(',');
            Object value = values[i];
            if (value == null) continue;
            String text = String.valueOf(value);
            boolean quote = text.contains(",") || text.contains("\"") || text.contains("\n");
            if (quote) {
                row.append('"').append(text.replace("\"", "\"\"")).append('"');
            } else {
                row.append(text);
            }
        }
        return row.toString();
    }

    /** Applies SUSPEND/ACTIVATE to a bounded batch, reporting each outcome. */
    @Transactional
    public List<BulkActionResult> bulkUserAction(UUID actorId, String actorLabel, BulkUserActionRequest request) {
        if (request.userIds() == null || request.userIds().isEmpty()) {
            throw new IllegalArgumentException("Select at least one account");
        }
        if (request.userIds().size() > 200) {
            throw new IllegalArgumentException("At most 200 accounts per batch");
        }
        String action = request.action() == null ? "" : request.action().trim().toUpperCase(java.util.Locale.ROOT);
        if (!"SUSPEND".equals(action) && !"ACTIVATE".equals(action)) {
            throw new IllegalArgumentException("Action must be SUSPEND or ACTIVATE");
        }
        List<BulkActionResult> results = new java.util.ArrayList<>();
        for (UUID userId : request.userIds()) {
            if (actorId.equals(userId)) {
                results.add(new BulkActionResult(userId, false, "You cannot change your own account"));
                continue;
            }
            try {
                if ("SUSPEND".equals(action)) {
                    suspendUser(actorId, actorLabel, userId, request.reason());
                } else {
                    activateUser(actorId, actorLabel, userId);
                }
                results.add(new BulkActionResult(userId, true, null));
            } catch (Exception e) {
                results.add(new BulkActionResult(userId, false, e.getMessage()));
            }
        }
        return results;
    }

    /** Rebuilds the external provider search index. */
    @Transactional
    public boolean reindexProviders(UUID actorId, String actorLabel) {
        boolean ran = adminProviderPort.reindexSearch();
        auditService.record(actorId, resolveActor(actorId, actorLabel), "PROVIDER_SEARCH_REINDEXED",
                "SYSTEM", null, Map.of("indexed", ran));
        return ran;
    }

    @Transactional(readOnly = true)
    public List<AdminApiKeyView> listApiKeys() {
        return apiKeys.findAllByOrderByCreatedAtDesc().stream()
                .map(AdminService::toApiKeyView).toList();
    }

    @Transactional
    public CreatedApiKeyResponse createApiKey(UUID actorId, String actorLabel, CreateApiKeyRequest request) {
        String owner = request.owner() == null ? "" : request.owner().trim();
        if (owner.isEmpty()) {
            throw new IllegalArgumentException("Owner is required");
        }
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String plaintext = brand.codePrefix().toLowerCase(java.util.Locale.ROOT) + "_"
                + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        ApiKey key = new ApiKey();
        key.setKeyHash(org.apache.commons.codec.digest.DigestUtils.sha256Hex(plaintext));
        key.setOwner(owner);
        key.setPermissions(request.permissions() == null || request.permissions().isBlank()
                ? "read" : request.permissions().trim().toLowerCase(java.util.Locale.ROOT));
        key.setExpiresAt(request.expiresAt());
        apiKeys.save(key);
        auditService.record(actorId, resolveActor(actorId, actorLabel), "API_KEY_CREATED", "API_KEY",
                key.getId(), Map.of("owner", owner, "permissions", key.getPermissions()));
        return new CreatedApiKeyResponse(key.getId(), key.getOwner(), plaintext,
                key.getPermissions(), key.getExpiresAt());
    }

    @Transactional
    public void revokeApiKey(UUID actorId, String actorLabel, UUID keyId) {
        ApiKey key = apiKeys.findById(keyId)
                .orElseThrow(() -> new NoSuchElementException("API key not found"));
        if (key.isRevoked()) {
            throw new IllegalArgumentException("This API key is already revoked");
        }
        key.setRevoked(true);
        apiKeys.save(key);
        auditService.record(actorId, resolveActor(actorId, actorLabel), "API_KEY_REVOKED", "API_KEY",
                keyId, Map.of("owner", key.getOwner()));
    }

    private static AdminApiKeyView toApiKeyView(ApiKey key) {
        return new AdminApiKeyView(key.getId(), key.getOwner(), key.getPermissions(),
                key.getExpiresAt(), key.isRevoked(), key.getCreatedAt());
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
        Map<String, Object> metadata = statusChange(before.status(), after.status());
        metadata.put("providerId", before.providerId().toString());
        metadata.put("type", before.type());
        if (note != null && !note.isBlank()) {
            metadata.put("note", note.trim());
        }
        auditService.record(actorId, resolveActor(actorId, actorLabel), "PROVIDER_DOCUMENT_REVIEWED",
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

    @Transactional(readOnly = true)
    public List<AdminIdentityPort.SessionRow> sessions(UUID userId) {
        return adminIdentityPort.sessions(userId);
    }

    @Transactional
    public void revokeSessions(UUID actorId, String actorLabel, UUID userId) {
        int count = adminIdentityPort.sessions(userId).size();
        adminIdentityPort.revokeSessions(userId);
        auditService.record(actorId, resolveActor(actorId, actorLabel), "USER_SESSIONS_REVOKED",
                "USER", userId, Map.of("revoked", count));
    }

    @Transactional(readOnly = true)
    public AdminInsightsPort.Insights insights(int days) {
        int window = Math.min(Math.max(days, 1), 365);
        java.time.Instant to = java.time.Instant.now();
        return adminInsightsPort.insights(to.minus(java.time.Duration.ofDays(window)), to);
    }

    @Transactional(readOnly = true)
    public String exportAudit(String action, String targetType) {
        PagedResponse<AdminAuditResponse> page = auditService.search(action, targetType, 0, 5000);
        StringBuilder csv = new StringBuilder(
                "id,created_at,actor_id,actor_label,action,target_type,target_id,metadata\n");
        for (AdminAuditResponse row : page.content()) {
            csv.append(csvRow(row.id(), row.createdAt(), row.actorId(), row.actorLabel(), row.action(),
                    row.targetType(), row.targetId(), metadata(row.metadata()))).append('\n');
        }
        return csv.toString();
    }

    private static String metadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "";
        }
        StringBuilder value = new StringBuilder();
        metadata.forEach((key, entry) -> {
            if (value.length() > 0) value.append("; ");
            value.append(key).append('=').append(entry);
        });
        return value.toString();
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminTransactionView> searchTransactions(String status, int page, int size) {
        PagedResponse<AdminPaymentPort.TransactionRow> rows =
                adminPaymentPort.searchTransactions(status, page, size);
        Map<UUID, String> providerNames = adminProviderPort.names(
                rows.content().stream().map(AdminPaymentPort.TransactionRow::providerId).distinct().toList());
        Map<UUID, String> clientNames = adminUserDirectoryPort.displayNames(
                rows.content().stream().map(AdminPaymentPort.TransactionRow::userId).distinct().toList());
        return PagedResponse.of(
                rows.content().stream().map(row -> new AdminTransactionView(
                        row.id(), row.userId(), clientNames.getOrDefault(row.userId(), "Client"),
                        row.providerId(), providerNames.getOrDefault(row.providerId(), "Provider"),
                        row.amount(), row.fee(), row.netAmount(), row.currency(), row.status(),
                        row.paymentIntentId(), row.failureMessage(), row.createdAt(), row.completedAt()))
                        .toList(),
                rows.page(), rows.size(), rows.totalElements());
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminPayoutView> searchPayouts(String status, int page, int size) {
        PagedResponse<AdminPaymentPort.PayoutRow> rows = adminPaymentPort.searchPayouts(status, page, size);
        Map<UUID, String> providerNames = adminProviderPort.names(
                rows.content().stream().map(AdminPaymentPort.PayoutRow::providerId).distinct().toList());
        return PagedResponse.of(
                rows.content().stream().map(row -> new AdminPayoutView(
                        row.id(), row.providerId(), providerNames.getOrDefault(row.providerId(), "Provider"),
                        row.amount(), row.currency(), row.status(), row.transferId(),
                        row.createdAt(), row.paidAt()))
                        .toList(),
                rows.page(), rows.size(), rows.totalElements());
    }

    @Transactional(readOnly = true)
    public AdminTransactionDetailView transactionDetail(UUID transactionId) {
        AdminPaymentPort.TransactionDetail detail = adminPaymentPort.findTransactionDetail(transactionId)
                .orElseThrow(() -> new NoSuchElementException("Transaction not found"));
        String clientName = adminUserDirectoryPort.displayNames(List.of(detail.userId()))
                .getOrDefault(detail.userId(), "Client");
        String providerName = adminProviderPort.names(List.of(detail.providerId()))
                .getOrDefault(detail.providerId(), "Provider");
        return new AdminTransactionDetailView(
                detail.id(), detail.userId(), clientName, detail.providerId(), providerName,
                detail.serviceId(), detail.amount(), detail.fee(), detail.netAmount(),
                detail.refundedAmount(), detail.refundReason(), detail.currency(), detail.status(),
                detail.paymentIntentId(), detail.chargeId(), detail.transferId(),
                detail.failureMessage(), detail.createdAt(), detail.completedAt());
    }

    public void refundTransaction(UUID actorId, String actorLabel, UUID transactionId) {
        refundTransaction(actorId, actorLabel, transactionId, null, null);
    }

    /** Not transactional: the payment module calls the payment provider and commits its own steps. */
    public void refundTransaction(UUID actorId, String actorLabel, UUID transactionId,
                                  java.math.BigDecimal amount, String reason) {
        AdminPaymentPort.TransactionDetail before = adminPaymentPort.findTransactionDetail(transactionId)
                .orElseThrow(() -> new NoSuchElementException("Transaction not found"));
        RuntimeException failure = attempt(() -> adminPaymentPort.refund(transactionId, amount, reason));
        AdminPaymentPort.TransactionDetail after = adminPaymentPort.findTransactionDetail(transactionId)
                .orElse(before);
        Map<String, Object> metadata = statusChange(before.status(), after.status());
        metadata.put("amount", before.amount());
        metadata.put(failure == null ? "refunded" : "requested", amount == null ? before.amount() : amount);
        metadata.put("totalRefunded", after.refundedAmount());
        if (reason != null && !reason.isBlank()) {
            metadata.put("reason", reason.trim());
        }
        metadata.put("currency", before.currency());
        metadata.put("providerId", before.providerId().toString());
        if (failure != null) {
            metadata.put("error", String.valueOf(failure.getMessage()));
        }
        auditService.record(actorId, resolveActor(actorId, actorLabel),
                failure == null ? "PAYMENT_REFUNDED" : "PAYMENT_REFUND_ATTEMPTED",
                "PAYMENT", transactionId, metadata);
        if (failure != null) {
            throw failure;
        }
    }

    public void retryPayout(UUID actorId, String actorLabel, UUID payoutId) {
        AdminPaymentPort.PayoutRow before = adminPaymentPort.findPayout(payoutId)
                .orElseThrow(() -> new NoSuchElementException("Payout not found"));
        RuntimeException failure = attempt(() -> adminPaymentPort.retryPayout(payoutId));
        String after = adminPaymentPort.findPayout(payoutId).orElse(before).status();
        Map<String, Object> metadata = statusChange(before.status(), after);
        metadata.put("amount", before.amount());
        metadata.put("currency", before.currency());
        metadata.put("providerId", before.providerId().toString());
        if (failure != null) {
            metadata.put("error", String.valueOf(failure.getMessage()));
        }
        auditService.record(actorId, resolveActor(actorId, actorLabel),
                failure == null ? "PAYOUT_RETRIED" : "PAYOUT_RETRY_ATTEMPTED",
                "PAYOUT", payoutId, metadata);
        if (failure != null) {
            throw failure;
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminAuditResponse> audit(String action, String targetType, int page, int size) {
        return auditService.search(action, targetType, page, size);
    }

    /** A failed attempt may still be completed later by the payment module, so it is audited too. */
    private static RuntimeException attempt(Runnable action) {
        try {
            action.run();
            return null;
        } catch (RuntimeException e) {
            return e;
        }
    }

    /** Falls back to the actor's profile name when the token carries no email. */
    private String resolveActor(UUID actorId, String label) {
        if (label != null && !label.isBlank()) {
            return label;
        }
        return adminUserDirectoryPort.displayNames(List.of(actorId))
                .getOrDefault(actorId, actorId.toString());
    }

    private static Map<String, Object> statusChange(String previous, String next) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("previousStatus", previous);
        metadata.put("newStatus", next);
        return metadata;
    }
}
