package ma.nobti.identity.infra.persistence;

import ma.nobti.identity.domain.model.CredentialPassword;
import ma.nobti.identity.domain.port.CredentialPasswordRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaCredentialPasswordRepository extends JpaRepository<CredentialPassword, UUID>, CredentialPasswordRepository {
}
