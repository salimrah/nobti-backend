package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.admin.application.dto.AdminUserDetailView;
import ma.nobti.admin.application.dto.BulkActionResult;
import ma.nobti.admin.application.dto.BulkUserActionRequest;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.model.UserStatus;
import ma.nobti.shared.domain.port.AdminIdentityPort;
import ma.nobti.shared.domain.port.AdminRolePort;
import ma.nobti.shared.domain.port.AdminUserDirectoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/** User accounts: search, suspend, roles and sessions. */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final AdminIdentityPort adminIdentityPort;
    private final AdminUserDirectoryPort adminUserDirectoryPort;
    private final AdminAuditService auditService;
    private final AdminRolePort adminRolePort;
    private final AdminActors actors;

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
        Map<String, Object> metadata = AuditMetadata.statusChange(previous, "DISABLED");
        if (reason != null && !reason.isBlank()) {
            metadata.put("reason", reason.trim());
        }
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "USER_SUSPENDED", "USER", userId, metadata);
    }

    @Transactional
    public void activateUser(UUID actorId, String actorLabel, UUID userId) {
        String previous = adminIdentityPort.findUser(userId).map(AdminIdentityPort.UserState::status).orElse(null);
        adminIdentityPort.activateUser(userId);
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "USER_ACTIVATED", "USER", userId,
                AuditMetadata.statusChange(previous, "ACTIVE"));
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
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "USER_ROLES_CHANGED",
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
            csv.append(Csv.row(row.id(), row.firstName(), row.lastName(), row.email(), row.phone(),
                    row.status(), String.join("|", row.roles()), row.createdAt())).append('\n');
        }
        return csv.toString();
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

    @Transactional(readOnly = true)
    public List<AdminIdentityPort.SessionRow> sessions(UUID userId) {
        return adminIdentityPort.sessions(userId);
    }

    @Transactional
    public void revokeSessions(UUID actorId, String actorLabel, UUID userId) {
        int count = adminIdentityPort.sessions(userId).size();
        adminIdentityPort.revokeSessions(userId);
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "USER_SESSIONS_REVOKED",
                "USER", userId, Map.of("revoked", count));
    }
}
