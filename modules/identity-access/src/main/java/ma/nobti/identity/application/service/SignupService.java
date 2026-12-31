package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.EmailQueue;
import ma.nobti.identity.domain.port.EmailTexts;
import ma.nobti.identity.domain.port.HashService;
import ma.nobti.identity.domain.port.PasswordHasher;
import ma.nobti.identity.domain.port.PasswordPolicy;
import ma.nobti.identity.domain.port.UserRolePort;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.*;
import ma.nobti.identity.domain.port.UserProfileProvisioningPort;
import ma.nobti.identity.domain.port.CredentialPasswordRepository;
import ma.nobti.identity.domain.port.VerificationChallengeRepository;
import ma.nobti.identity.domain.port.UserRepository;
import org.springframework.stereotype.Service;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.event.UserSignedUpEvent;
import ma.nobti.shared.domain.model.OnboardingStatus;
import ma.nobti.shared.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SignupService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository users;
    private final CredentialPasswordRepository credentialPasswords;
    private final PasswordHasher passwordHasher;
    private final PasswordPolicy passwordPolicy;
    private final VerificationChallengeRepository verificationChallenges;
    private final EmailQueue emails;
    private final AuditService auditService;
    private final EventBus eventBus;
    private final UserProfileProvisioningPort userProfileProvisioning;
    private final HashService hashService;
    private final UserRolePort userRolePort;
    private final EmailOwnershipService emailOwnership;
    private final EmailTexts emailTexts;

    @Transactional
    public SignupResult signup(SignupData data, Locale locale) {
        passwordPolicy.validate(data.password());

        String emailNorm = data.email().trim().toLowerCase(Locale.ROOT);
        String emailHash = hashService.hash(emailNorm);

        // Also needed for the same response time when the address is taken.
        String passwordHash = passwordHasher.hash(data.password());

        if (users.findByEmailHash(emailHash).isPresent()) {
            // Only the owner of the address may learn that it has an account.
            sendEmail(emailNorm, "exists", Map.of(), locale);
            return new SignupResult(UUID.randomUUID(), emailNorm, false);
        }

        User user = users.save(User.builder()
                .email(emailNorm)
                .emailHash(emailHash)
                .status(UserStatus.PENDING)
                .build());

        String firstName = data.firstName();
        String lastName = data.lastName();
        String displayName = firstName != null
                ? firstName + (lastName != null ? " " + lastName : "")
                : null;
        userProfileProvisioning.createProfile(user.getId(), firstName, lastName, displayName);
        userRolePort.assignRole(user.getId(), "USER");

        credentialPasswords.save(CredentialPassword.builder()
                .user(user)
                .passwordHash(passwordHash)
                .build());

        String verificationCode = generateVerificationCode();
        verificationChallenges.save(VerificationChallenge.builder()
                .user(user)
                .challengeType("email_verify")
                .codeHash(hashService.hash(verificationCode))
                .maxAttempts(5)
                .expiresAt(Instant.now().plusSeconds(86400))
                .build());

        sendEmail(emailNorm, "verify", Map.of("code", verificationCode), locale);

        auditService.record(user.getId(), "SIGNUP", null, null);
        eventBus.publish(new UserSignedUpEvent(user.getId().toString(), emailNorm, user.getPhone(), user.getStatus(), user.getOnboardingStatus()));

        return new SignupResult(user.getId(), emailNorm, false);
    }

    @Transactional
    public void verifyEmail(String email, String code) {
        String emailNorm = email.trim().toLowerCase(Locale.ROOT);
        String emailHash = hashService.hash(emailNorm);

        User user = users.findByEmailHash(emailHash)
                .orElseThrow(() -> new ValidationException(ErrorCode.VALIDATION_ERROR, "Invalid or expired verification code"));

        String codeHash = hashService.hash(code);
        VerificationChallenge challenge = verificationChallenges
                .findByChallengeTypeAndCodeHashAndConsumedAtIsNull("email_verify", codeHash)
                .orElseThrow(() -> new ValidationException(ErrorCode.VALIDATION_ERROR, "Invalid or expired verification code"));

        if (challenge.isExpired()) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Invalid or expired verification code");
        }

        if (!challenge.getUser().getId().equals(user.getId())) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Invalid or expired verification code");
        }

        challenge.consume();
        verificationChallenges.save(challenge);

        emailOwnership.proven(user, true);

        auditService.record(user.getId(), "EMAIL_VERIFIED", null, null);
    }

    @Transactional
    public void resendVerification(String email, Locale locale) {
        String emailNorm = email.trim().toLowerCase(Locale.ROOT);
        String emailHash = hashService.hash(emailNorm);

        User user = users.findByEmailHash(emailHash).orElse(null);

        // No account, nothing left to verify, or suspended. The caller cannot tell which.
        if (user == null || user.getStatus() != UserStatus.PENDING) {
            return;
        }
        String verificationCode = generateVerificationCode();
        verificationChallenges.save(VerificationChallenge.builder()
                .user(user)
                .challengeType("email_verify")
                .codeHash(hashService.hash(verificationCode))
                .maxAttempts(5)
                .expiresAt(Instant.now().plusSeconds(86400))
                .build());

        sendEmail(emailNorm, "verify", Map.of("code", verificationCode), locale);
    }

    private String generateVerificationCode() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).substring(0, 32);
    }

    private void sendEmail(String email, String text, Map<String, Object> variables, Locale locale) {
        emails.add(email, emailTexts.get(text + ".subject", variables, locale),
                emailTexts.get(text + ".body", variables, locale));
    }

    public record SignupData(String email, String password, String firstName, String lastName) {}
    public record SignupResult(UUID userId, String email, boolean emailVerified) {}
}
