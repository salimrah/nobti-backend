package ma.nobti.activity.application;

import ma.nobti.shared.domain.port.AdminAuditPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/** What admins see and do with the recorded data. */
@Service
public class DataService {

    private static final Logger log = LoggerFactory.getLogger(DataService.class);

    private final DataPort data;
    private final ObjectProvider<AdminAuditPort> audit;

    public DataService(DataPort data, ObjectProvider<AdminAuditPort> audit) {
        this.data = data;
        this.audit = audit;
    }

    public DataOverview overview() {
        return data.overview();
    }

    public DataOverview check(UUID adminId) {
        data.check();
        write(adminId, "DATA_CHECKED", null);
        return data.overview();
    }

    public void rebuild(UUID adminId) {
        write(adminId, "DATA_REBUILT", null);
        Thread.ofVirtual().name("activity-rebuild").start(() -> {
            try {
                data.rebuild();
            } catch (RuntimeException e) {
                log.error("Could not build the data again", e);
            }
        });
    }

    public DataOverview markTest(UUID adminId, UUID providerId, boolean test) {
        data.markTest(providerId, test);
        write(adminId, test ? "TEST_BUSINESS_MARKED" : "TEST_BUSINESS_UNMARKED", providerId);
        return data.overview();
    }

    private void write(UUID adminId, String action, UUID providerId) {
        audit.ifAvailable(log -> log.record(adminId, null, action, providerId == null ? "DATA" : "PROVIDER",
                providerId, Map.of()));
    }
}
