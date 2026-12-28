package ma.nobti.identity.infrastructure;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.AuthToken;
import ma.nobti.identity.application.dto.ActiveSessionView;
import ma.nobti.identity.domain.model.RefreshToken;
import ma.nobti.identity.domain.model.SignedTokenType;
import ma.nobti.identity.domain.model.User;
import ma.nobti.shared.domain.model.OnboardingStatus;
import ma.nobti.identity.domain.repository.RefreshTokenRepository;
import ma.nobti.identity.domain.port.RevokedTokenStore;
import ma.nobti.identity.domain.service.TokenPort;
import ma.nobti.identity.infrastructure.config.JwtTokenProperties;
import ma.nobti.identity.infrastructure.crypto.JwtKeyManager;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import org.apache.commons.codec.digest.DigestUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TokenService implements TokenPort {

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    private final JwtTokenProperties props;
    private final RefreshTokenRepository refreshRepo;
    private final JwtKeyManager keyManager;
    private final RevokedTokenStore revokedTokenStore;

    @Transactional
    public AuthToken issueForUser(User user, UUID deviceId) {
        refreshRepo.lockSessionsOf(user.getId());
        return issue(user, deviceId, UUID.randomUUID(), null);
    }

    /** Issues tokens for a session (token family). The caller must hold the user's session lock. */
    private AuthToken issue(User user, UUID deviceId, UUID familyId, UUID rotationParentId) {
        int activeCount = refreshRepo.countByUserIdAndRevokedAtIsNull(user.getId());
        int maxSessions = props.jwt.maxActiveSessions;
        if (activeCount >= maxSessions) {
            List<RefreshToken> activeTokens = refreshRepo.findByUserIdAndRevokedAtIsNull(user.getId());
            activeTokens.sort(Comparator.comparing(RefreshToken::getLastUsedAt));
            int toEvict = activeCount - maxSessions + 1;
            for (int i = 0; i < toEvict && i < activeTokens.size(); i++) {
                RefreshToken oldest = activeTokens.get(i);
                endSession(oldest.getFamilyId(), "evicted: max sessions exceeded");
                log.info("Evicted oldest session {} for user {} (max {} active)", oldest.getId(), user.getId(), maxSessions);
            }
        }

        String access = signAccessToken(user, familyId);
        String refresh = secureRandomUrlSafe(64);
        var rt = RefreshToken.builder()
                .user(user)
                .tokenHash(sha256(refresh))
                .deviceId(deviceId)
                .familyId(familyId)
                .rotationParentId(rotationParentId)
                .expiresAt(Instant.now().plusSeconds(props.jwt.refreshTokenTtlDays * 86400L))
                .build();
        refreshRepo.save(rt);
        boolean isNewUser = user.getOnboardingStatus() == OnboardingStatus.NEW;
        return new AuthToken(access, refresh, props.jwt.accessTokenTtlSeconds, isNewUser);
    }

    /**
     * Exchanges a refresh token, which works only once. A second use means that it was copied, so the
     * whole session ends. That must be committed although the request fails, hence noRollbackFor.
     */
    @Transactional(noRollbackFor = ValidationException.class)
    public AuthToken refresh(String refreshToken) {
        var record = refreshRepo.findByTokenHash(sha256(refreshToken))
                .orElseThrow(() -> new IllegalArgumentException("Invalid refresh token"));
        User user = record.getUser();
        refreshRepo.lockSessionsOf(user.getId());

        if (refreshRepo.markRotated(record.getId(), Instant.now()) == 0) {
            log.warn("Refresh token reuse detected for user {}, ending the session", user.getId());
            endSession(record.getFamilyId(), "reuse detected");
            throw new ValidationException(ErrorCode.AUTH_TOKEN_REUSE, "Refresh token reuse detected");
        }
        if (record.getExpiresAt().isBefore(Instant.now())) throw new IllegalArgumentException("Expired refresh token");

        return issue(user, record.getDeviceId(), record.getFamilyId(), record.getId());
    }

    @Transactional
    public void revokeAllUserTokens(UUID userId) {
        refreshRepo.lockSessionsOf(userId);
        refreshRepo.findByUserIdAndRevokedAtIsNull(userId)
                .forEach(rt -> endSession(rt.getFamilyId(), "revoke_all"));
    }

    @Transactional
    public boolean revokeSession(UUID tokenId, UUID userId) {
        refreshRepo.lockSessionsOf(userId);
        var token = refreshRepo.findActiveByIdAndUserId(tokenId, userId);
        token.ifPresent(rt -> endSession(rt.getFamilyId(), "revoked by user"));
        return token.isPresent();
    }

    /** Revokes the session's refresh token and every access token issued for it. */
    private void endSession(UUID familyId, String reason) {
        refreshRepo.revokeFamily(familyId, reason, Instant.now());
        revokedTokenStore.revoke(familyId.toString(), Duration.ofSeconds(props.jwt.accessTokenTtlSeconds));
    }

    @Transactional(readOnly = true)
    public List<ActiveSessionView> getActiveSessions(UUID userId) {
        return refreshRepo.findByUserIdAndRevokedAtIsNull(userId).stream()
                .map(rt -> new ActiveSessionView(
                        rt.getId(),
                        rt.getCreatedAt(),
                        rt.getExpiresAt(),
                        rt.getLastUsedAt()))
                .toList();
    }

    @Override
    public String issueMfaToken(User user) {
        try {
            var now = Instant.now();
            var claims = new JWTClaimsSet.Builder()
                    .subject(user.getId().toString())
                    .jwtID(UUID.randomUUID().toString())
                    .issuer(props.jwt.issuer)
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(300)))
                    .claim(SignedTokenType.CLAIM, SignedTokenType.MFA.value())
                    .build();
            var jwt = new SignedJWT(keyManager.currentHeader(), claims);
            jwt.sign(new RSASSASigner(keyManager.currentPrivateKey()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to issue MFA token", e);
        }
    }

    @Override
    public Optional<UUID> verifyMfaToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            for (RSAPublicKey key : keyManager.allPublicKeys()) {
                if (!jwt.verify(new RSASSAVerifier(key))) {
                    continue;
                }
                var claims = jwt.getJWTClaimsSet();
                if (!SignedTokenType.MFA.value().equals(claims.getStringClaim(SignedTokenType.CLAIM))
                        || !Objects.equals(claims.getIssuer(), props.jwt.issuer)
                        || claims.getExpirationTime() == null
                        || claims.getExpirationTime().before(new Date())) {
                    return Optional.empty();
                }
                return Optional.of(UUID.fromString(claims.getSubject()));
            }
        } catch (Exception e) {
            log.debug("Rejected MFA token: {}", e.getMessage());
        }
        return Optional.empty();
    }

    private String signAccessToken(User user, UUID familyId) {
        try {
            var jti = UUID.randomUUID().toString();
            PrivateKey pk = keyManager.currentPrivateKey();
            JWSSigner signer = new RSASSASigner(pk);
            var now = Instant.now();
            var claims = new JWTClaimsSet.Builder()
                    .subject(user.getId().toString())
                    .jwtID(jti)
                    .issuer(props.jwt.issuer)
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(props.jwt.accessTokenTtlSeconds)))
                    .claim(SignedTokenType.CLAIM, SignedTokenType.ACCESS.value())
                    .claim(SignedTokenType.SESSION_CLAIM, familyId.toString())
                    .claim("scope", "user")
                    .claim("onboarding_status", user.getOnboardingStatus() != null ? user.getOnboardingStatus().name() : "NEW")
                    .build();
            var jwt = new SignedJWT(keyManager.currentHeader(), claims);
            jwt.sign(signer);
            return jwt.serialize();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    /** Revokes an access token and ends the session it belongs to. */
    @Transactional
    public void revoke(String accessToken) {
        try {
            var signedJWT = SignedJWT.parse(accessToken);
            if (!isSignedByUs(signedJWT)) {
                return;
            }
            var claims = signedJWT.getJWTClaimsSet();
            var exp = claims.getExpirationTime();
            if (claims.getJWTID() != null && exp != null) {
                long ttl = exp.toInstant().getEpochSecond() - Instant.now().getEpochSecond();
                if (ttl > 0) {
                    revokedTokenStore.revoke(claims.getJWTID(), Duration.ofSeconds(ttl));
                }
            }
            String session = claims.getStringClaim(SignedTokenType.SESSION_CLAIM);
            if (session != null) {
                refreshRepo.lockSessionsOf(UUID.fromString(claims.getSubject()));
                endSession(UUID.fromString(session), "logout");
            }
        } catch (ParseException | JOSEException e) {
            throw new IllegalArgumentException("Invalid access token", e);
        }
    }

    private boolean isSignedByUs(SignedJWT jwt) throws JOSEException {
        for (RSAPublicKey key : keyManager.allPublicKeys()) {
            if (jwt.verify(new RSASSAVerifier(key))) {
                return true;
            }
        }
        return false;
    }

    @Transactional
    public void revokeRefreshToken(String tokenHash) {
        refreshRepo.findByTokenHash(tokenHash).ifPresent(rt -> {
            refreshRepo.lockSessionsOf(rt.getUser().getId());
            endSession(rt.getFamilyId(), "logout");
        });
    }

    private static String secureRandomUrlSafe(int bytes) {
        byte[] buf = new byte[bytes];
        new java.security.SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }
    private static String sha256(String s){
        return DigestUtils.sha256Hex(s);
    }
}