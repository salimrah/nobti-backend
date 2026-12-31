package ma.nobti.identity.infra.persistence;

import ma.nobti.identity.domain.model.UserIdentity;
import ma.nobti.identity.domain.port.UserIdentityRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaUserIdentityRepository extends JpaRepository<UserIdentity, UUID>, UserIdentityRepository {
}
