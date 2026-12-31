package ma.nobti.user.infra.persistence;

import ma.nobti.user.domain.model.Role;
import ma.nobti.user.domain.port.RoleRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface JpaRoleRepository extends JpaRepository<Role, UUID>, RoleRepository {

    Role findByName(String name);
}
