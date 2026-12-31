package ma.nobti.identity.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import ma.nobti.identity.domain.model.SecurityLog;
import ma.nobti.identity.domain.port.CallerPort;
import ma.nobti.identity.domain.port.SecurityLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Service
@Transactional
public class AuditService {
    private final SecurityLogRepository repo;
    private final CallerPort caller;
    private static final ObjectMapper mapper = new ObjectMapper();

    public AuditService(SecurityLogRepository repo, CallerPort caller) {
        this.repo = repo;
        this.caller = caller;
    }

    public void record(UUID userId, String eventType, String ip, String userAgent) {
        record(userId, eventType, ip, userAgent, null);
    }

    public void record(UUID userId, String eventType, String ip, String userAgent, Map<String, Object> metadata) {
        repo.save(SecurityLog.builder()
                .userId(userId)
                .eventType(eventType)
                .ipAddress(ip != null ? ip : caller.address())
                .userAgent(userAgent != null ? userAgent : caller.userAgent())
                .payload(metadata == null ? "{}" : mapper.valueToTree(metadata).toString())
                .build());
    }
}
