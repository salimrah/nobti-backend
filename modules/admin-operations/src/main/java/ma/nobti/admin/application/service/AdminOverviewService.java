package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.admin.application.dto.AdminAuditResponse;
import ma.nobti.admin.application.dto.AdminStatsResponse;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.port.AdminIdentityPort;
import ma.nobti.shared.domain.port.AdminInsightsPort;
import ma.nobti.shared.domain.port.AdminProviderPort;
import ma.nobti.shared.domain.port.AdminQueuePort;
import ma.nobti.shared.domain.port.AdminUserPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/** Numbers of the platform, and the audit trail. */
@Service
@RequiredArgsConstructor
public class AdminOverviewService {

    private final AdminIdentityPort adminIdentityPort;
    private final AdminQueuePort adminQueuePort;
    private final AdminUserPort adminUserPort;
    private final AdminProviderPort adminProviderPort;
    private final AdminAuditService auditService;
    private final AdminInsightsPort adminInsightsPort;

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
            csv.append(Csv.row(row.id(), row.createdAt(), row.actorId(), row.actorLabel(), row.action(),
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
    public PagedResponse<AdminAuditResponse> audit(String action, String targetType, int page, int size) {
        return auditService.search(action, targetType, page, size);
    }
}
