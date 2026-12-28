package ma.nobti.user.domain.port;

import ma.nobti.user.domain.model.Role;

import java.util.Optional;
import java.util.UUID;

public interface RoleRepository {
    Optional<Role> findById(UUID id);
    Role findByName(String name);
    Role save(Role role);
}
