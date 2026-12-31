package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.CredentialPassword;

import java.util.Optional;
import java.util.UUID;

public interface CredentialPasswordRepository {
    CredentialPassword save(CredentialPassword credentialPassword);
    void delete(CredentialPassword credentialPassword);
    Optional<CredentialPassword> findByUserId(UUID userId);
}
