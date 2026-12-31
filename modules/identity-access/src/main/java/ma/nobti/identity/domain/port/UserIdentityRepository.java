package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.UserIdentity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserIdentityRepository {
    UserIdentity save(UserIdentity userIdentity);
    void delete(UserIdentity userIdentity);
    void deleteAll(Iterable<? extends UserIdentity> all);
    Optional<UserIdentity> findByProviderTypeAndIdentifierHash(String providerType, String identifierHash);
    List<UserIdentity> findByUserId(UUID userId);
    List<UserIdentity> findByUserIdAndIsPrimaryTrue(UUID userId);
}
