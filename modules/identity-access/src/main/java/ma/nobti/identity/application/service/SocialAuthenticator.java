package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.HashService;
import ma.nobti.identity.domain.port.UserRolePort;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.domain.model.*;
import ma.nobti.identity.application.dto.SocialAuthRequest;
import ma.nobti.identity.domain.port.UserProfileProvisioningPort;
import ma.nobti.identity.domain.port.UserIdentityRepository;
import ma.nobti.identity.domain.port.UserRepository;
import ma.nobti.identity.domain.event.UserAuthenticatedEvent;
import org.springframework.stereotype.Service;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.event.UserSignedUpEvent;
import ma.nobti.shared.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SocialAuthenticator implements Authenticator<SocialAuthRequest, AuthToken> {

    private final SocialVerifierService socialVerifierService;
    private final UserIdentityRepository identities;
    private final UserRepository users;
    private final LoginCompletionService loginCompletion;
    private final AuditService auditService;
    private final EventBus eventBus;
    private final UserProfileProvisioningPort userProfileProvisioning;
    private final HashService hashService;
    private final UserRolePort userRolePort;
    private final EmailOwnershipService emailOwnership;

    @Override public boolean supports(AuthMethod method) { return method == AuthMethod.SOCIAL; }

    @Override @Transactional
    public AuthToken authenticate(SocialAuthRequest req) {
        var profile = socialVerifierService.verify(req.provider(), req.idToken());
        var subHash = socialIdentifierHash(req.provider().name(), profile.subject());
        var existing = identities.findByProviderTypeAndIdentifierHash(
                req.provider().name().toLowerCase(Locale.ROOT), subHash);
        User user = existing.map(UserIdentity::getUser).orElseGet(() -> {
            // Ignore an unverified email completely: storing it would also reserve the address, and its
            // real owner would later be linked to this account.
            String email = profile.emailVerified() ? profile.email() : null;
            // Only link to an existing local account by email when the provider asserts the email is
            // verified. Trusting an unverified email would allow account takeover (an attacker could
            // present an OIDC identity whose email equals the victim's).
            var userByEmail = email != null
                    ? users.findByEmailHash(hashService.hash(email.toLowerCase(Locale.ROOT)))
                    : Optional.<User>empty();
            userByEmail.filter(found -> !found.isEmailVerified())
                    .ifPresent(found -> emailOwnership.proven(found, false));
            var u = userByEmail.orElseGet(() -> {
                String emailHash = email != null ? hashService.hash(email.toLowerCase(Locale.ROOT)) : null;
                var newUser = users.save(User.builder()
                        .id(UUID.randomUUID())
                        .email(email)
                        .emailHash(emailHash)
                        .emailVerified(email != null)
                        .status(UserStatus.ACTIVE)
                        .build());
                userProfileProvisioning.createProfile(newUser.getId(), null, null, profile.name());
                userRolePort.assignRole(newUser.getId(), "USER");
                eventBus.publish(new UserSignedUpEvent(
                        newUser.getId().toString(),
                        email,
                        null,
                        UserStatus.ACTIVE,
                        newUser.getOnboardingStatus()));
                return newUser;
            });
            String providerType = req.provider().name().toLowerCase(Locale.ROOT);
            identities.save(UserIdentity.builder()
                    .user(u)
                    .providerType(providerType)
                    .identifierHash(subHash)
                    // Required NOT NULL column — must be populated on insert.
                    .normalizedIdentifier(providerType + ":" + profile.subject().toLowerCase(Locale.ROOT))
                    .isPrimary(true)
                    .verifiedAt(Instant.now())
                    .build());
            return u;
        });
        auditService.record(user.getId(), "SOCIAL_LOGIN", null, null);
        eventBus.publish(new UserAuthenticatedEvent(user.getId().toString(), "oauth:" + req.provider().name().toLowerCase()));
        return loginCompletion.complete(user, req.deviceId());
    }

    private String socialIdentifierHash(String provider, String subject) {
        return hashService.hash(provider.toLowerCase(Locale.ROOT) + ":" + subject);
    }
}
