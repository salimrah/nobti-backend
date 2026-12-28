package ma.nobti.user.domain.port;

import ma.nobti.user.domain.model.UserRole;

import java.util.List;
import java.util.UUID;

public interface UserRoleRepository {

    UserRole save(UserRole userRole);

    List<UserRole> findByUserId(UUID userId);

    List<UserRole> findByRoleName(String roleName);

    long countByRoleName(String roleName);

    void remove(UserRole userRole);
}
