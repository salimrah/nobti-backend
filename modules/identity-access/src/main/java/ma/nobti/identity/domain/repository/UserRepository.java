package ma.nobti.identity.domain.repository;

import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import ma.nobti.identity.domain.model.User;
import ma.nobti.shared.domain.model.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmailHash(String emailHash);
    Optional<User> findByPhoneHash(String phoneHash);

    @Query("SELECT u.id FROM User u WHERE u.status = ma.nobti.shared.domain.model.UserStatus.DELETED"
            + " AND u.purgedAt IS NULL AND u.deletedAt < :cutoff")
    List<UUID> findIdsToPurge(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("UPDATE User u SET u.email = NULL, u.emailHash = NULL, u.phone = NULL, u.phoneHash = NULL,"
            + " u.lastLoginAt = NULL, u.lastFailedLoginAt = NULL, u.purgedAt = :now WHERE u.id = :id")
    void anonymize(@Param("id") UUID id, @Param("now") Instant now);

    long countByStatus(UserStatus status);
}

