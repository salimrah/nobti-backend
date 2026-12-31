package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.UserTotpSecret;

import java.util.Optional;
import java.util.UUID;

public interface UserTotpSecretRepository {
    Optional<UserTotpSecret> findById(UUID id);
    UserTotpSecret save(UserTotpSecret userTotpSecret);
    void delete(UserTotpSecret userTotpSecret);
}
