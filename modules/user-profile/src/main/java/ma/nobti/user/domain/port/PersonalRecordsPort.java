package ma.nobti.user.domain.port;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the other parts of the application store about a user. */
public interface PersonalRecordsPort {

    Map<String, List<Map<String, Object>>> findAll(UUID userId);
}
