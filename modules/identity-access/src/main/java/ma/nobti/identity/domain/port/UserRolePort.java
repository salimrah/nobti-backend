package ma.nobti.identity.domain.port;

import java.util.Set;
import java.util.UUID;

public interface UserRolePort {
    Set<String> findRolesByUserId(UUID userId);
    void assignRole(UUID userId, String role);
}
