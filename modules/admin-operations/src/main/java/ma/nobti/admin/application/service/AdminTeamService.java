package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.admin.application.dto.AdminAccountView;
import ma.nobti.admin.application.dto.CreateAdminRequest;
import ma.nobti.shared.domain.port.AdminIdentityPort;
import ma.nobti.shared.domain.port.AdminRolePort;
import ma.nobti.shared.domain.port.AdminUserDirectoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The accounts that may use the admin console. */
@Service
@RequiredArgsConstructor
public class AdminTeamService {

    private final AdminIdentityPort adminIdentityPort;
    private final AdminUserDirectoryPort adminUserDirectoryPort;
    private final AdminAuditService auditService;
    private final AdminRolePort adminRolePort;
    private final AdminActors actors;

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
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "ADMIN_CREATED", "USER", userId,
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
        auditService.record(actorId, actors.nameOf(actorId, actorLabel), "ADMIN_REVOKED", "USER", userId,
                Map.of("roles", before));
    }
}
