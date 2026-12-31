package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.User;
import ma.nobti.shared.domain.model.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository {
    Optional<User> findById(UUID id);
    User save(User user);
    long count();
    Optional<User> findByEmailHash(String emailHash);
    Optional<User> findByPhoneHash(String phoneHash);
    List<UUID> findIdsToPurge(Instant cutoff);
    void anonymize(UUID id, Instant now);

    long countByStatus(UserStatus status);
}

