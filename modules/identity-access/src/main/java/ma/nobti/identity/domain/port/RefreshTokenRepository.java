package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.RefreshToken;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository {
    RefreshToken save(RefreshToken refreshToken);
    Optional<RefreshToken> findByTokenHashAndRevokedAtIsNull(String tokenHash);
    Optional<RefreshToken> findByTokenHash(String tokenHash);
    List<RefreshToken> findByUserIdAndRevokedAtIsNull(UUID userId);
    int countByUserIdAndRevokedAtIsNull(UUID userId);
    int deleteByExpiresAtBefore(Instant cutoff);
    Optional<RefreshToken> findActiveByIdAndUserId(UUID id, UUID userId);

    /**
     * Makes session changes of one user wait for each other, so that a refresh cannot add a token to a
     * session that is being revoked. Held until the transaction ends.
     */
    Optional<UUID> lockSessionsOf(UUID userId);

    /** @return 1 if this call used up the token, 0 if it was already used or revoked. */
    int markRotated(UUID id, Instant now);
    int revokeFamily(UUID familyId, String reason, Instant now);
    int revokeIdleTokens(Instant cutoff);
}
