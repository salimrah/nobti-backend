package ma.nobti.admin.application.service;

import java.util.HashMap;
import java.util.Map;

/** What the audit trail says about a change. */
final class AuditMetadata {

    private AuditMetadata() {
    }

    /** Can be changed, so that the caller can add more. */
    static Map<String, Object> statusChange(String previous, String next) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("previousStatus", previous);
        metadata.put("newStatus", next);
        return metadata;
    }
}
