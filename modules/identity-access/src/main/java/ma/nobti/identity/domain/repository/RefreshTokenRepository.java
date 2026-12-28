package ma.nobti.identity.domain.repository;

import ma.nobti.identity.domain.model.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {
    Optional<RefreshToken> findByTokenHashAndRevokedAtIsNull(String tokenHash);
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    @Query("SELECT rt FROM RefreshToken rt WHERE rt.user.id = :userId AND rt.revokedAt IS NULL")
    List<RefreshToken> findByUserIdAndRevokedAtIsNull(@Param("userId") UUID userId);

    @Query("SELECT COUNT(rt) FROM RefreshToken rt WHERE rt.user.id = :userId AND rt.revokedAt IS NULL")
    int countByUserIdAndRevokedAtIsNull(@Param("userId") UUID userId);

    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE rt.expiresAt < :cutoff")
    int deleteByExpiresAtBefore(@Param("cutoff") Instant cutoff);

    @Query("SELECT rt FROM RefreshToken rt WHERE rt.id = :id AND rt.user.id = :userId AND rt.revokedAt IS NULL")
    Optional<RefreshToken> findActiveByIdAndUserId(@Param("id") UUID id, @Param("userId") UUID userId);

    /**
     * Makes session changes of one user wait for each other, so that a refresh cannot add a token to a
     * session that is being revoked. Held until the transaction ends.
     */
    @Query(value = "SELECT id FROM users WHERE id = :userId FOR NO KEY UPDATE", nativeQuery = true)
    Optional<UUID> lockSessionsOf(@Param("userId") UUID userId);

    /** @return 1 if this call used up the token, 0 if it was already used or revoked. */
    @Modifying
    @Query("UPDATE RefreshToken rt SET rt.revokedAt = :now, rt.revokeReason = 'rotated' WHERE rt.id = :id AND rt.revokedAt IS NULL")
    int markRotated(@Param("id") UUID id, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE RefreshToken rt SET rt.revokedAt = :now, rt.revokeReason = :reason WHERE rt.familyId = :familyId AND rt.revokedAt IS NULL")
    int revokeFamily(@Param("familyId") UUID familyId, @Param("reason") String reason, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE RefreshToken rt SET rt.revokedAt = CURRENT_TIMESTAMP WHERE rt.revokedAt IS NULL AND rt.lastUsedAt < :cutoff")
    int revokeIdleTokens(@Param("cutoff") Instant cutoff);
}
