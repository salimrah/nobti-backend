package ma.nobti.identity.infra.persistence;

import ma.nobti.identity.domain.model.UserTotpSecret;
import ma.nobti.identity.domain.port.UserTotpSecretRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaUserTotpSecretRepository extends JpaRepository<UserTotpSecret, UUID>, UserTotpSecretRepository {
}
