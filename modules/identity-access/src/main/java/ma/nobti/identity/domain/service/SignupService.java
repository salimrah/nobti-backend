package ma.nobti.identity.domain.service;

import ma.nobti.shared.domain.Brand;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.*;
import ma.nobti.identity.domain.port.UserProfileProvisioningPort;
import ma.nobti.identity.domain.repository.CredentialPasswordRepository;
import ma.nobti.identity.domain.repository.VerificationChallengeRepository;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.shared.DomainService;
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
import java.util.UUID;

@DomainService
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
    private final Brand brand;

    @Transactional
    public SignupResult signup(SignupData data) {
        passwordPolicy.validate(data.password());

        String emailNorm = data.email().trim().toLowerCase(Locale.ROOT);
        String emailHash = hashService.hash(emailNorm);

        // Also needed for the same response time when the address is taken.
        String passwordHash = passwordHasher.hash(data.password());

        if (users.findByEmailHash(emailHash).isPresent()) {
            // Only the owner of the address may learn that it has an account.
            sendAccountExistsEmail(emailNorm);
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

        String firstNameForEmail = data.firstName() != null ? data.firstName() : "User";
        sendVerificationEmail(emailNorm, firstNameForEmail, verificationCode);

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
    public void resendVerification(String email) {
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

        sendVerificationEmail(emailNorm, null, verificationCode);
    }

    private String generateVerificationCode() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).substring(0, 32);
    }

    private void sendVerificationEmail(String email, String firstName, String code) {
        String name = firstName != null ? firstName : "User";
        String subject = "Verify your " + brand.name() + " account";
        String body = """
                Hi %s,

                Your verification code is: %s

                This code expires in 24 hours.

                If you didn't create a %s account, please ignore this email.
                """.formatted(name, code, brand.name());

        emails.add(email, subject, body);
    }

    private void sendAccountExistsEmail(String email) {
        emails.add(email, "You already have a " + brand.name() + " account", """
                Hi,

                Someone tried to create a %s account with this email address, but there already is one.

                If it was you, log in instead. You can choose a new password with "Forgot password".

                If it was not you, you can ignore this email.
                """.formatted(brand.name()));
    }

    public record SignupData(String email, String password, String firstName, String lastName) {}
    public record SignupResult(UUID userId, String email, boolean emailVerified) {}
}
