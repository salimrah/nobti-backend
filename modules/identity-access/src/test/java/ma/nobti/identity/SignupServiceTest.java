package ma.nobti.identity;

import ma.nobti.identity.application.service.AuditService;
import ma.nobti.identity.application.service.SignupService;
import ma.nobti.identity.domain.port.EmailQueue;
import ma.nobti.identity.domain.port.EmailTexts;
import ma.nobti.identity.domain.port.HashService;
import ma.nobti.identity.domain.port.PasswordHasher;
import ma.nobti.identity.domain.port.PasswordPolicy;
import ma.nobti.identity.domain.port.UserRolePort;
import ma.nobti.identity.application.service.EmailOwnershipService;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.model.CredentialPassword;
import ma.nobti.identity.domain.model.VerificationChallenge;
import ma.nobti.identity.domain.port.UserProfileProvisioningPort;
import ma.nobti.identity.domain.port.CredentialPasswordRepository;
import ma.nobti.identity.domain.port.VerificationChallengeRepository;
import ma.nobti.identity.domain.port.UserRepository;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.event.UserSignedUpEvent;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.shared.domain.model.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SignupServiceTest {

    @Mock UserRepository users;
    @Mock CredentialPasswordRepository credentialPasswords;
    @Mock PasswordHasher passwordHasher;
    @Mock PasswordPolicy passwordPolicy;
    @Mock VerificationChallengeRepository verificationChallenges;
    @Mock EmailQueue emails;
    @Mock EmailTexts emailTexts;
    @Mock AuditService auditService;
    @Mock EventBus eventBus;
    @Mock UserProfileProvisioningPort userProfileProvisioning;
    @Mock HashService hashService;
    @Mock UserRolePort userRolePort;

    private SignupService service;

    @BeforeEach
    void setUp() {
        lenient().when(emailTexts.get(anyString(), any(), any()))
                .thenAnswer(call -> call.getArgument(0) + " " + call.getArgument(2));
        service = new SignupService(users, credentialPasswords, passwordHasher, passwordPolicy,
                verificationChallenges, emails, auditService, eventBus,
                userProfileProvisioning, hashService, userRolePort,
                new EmailOwnershipService(users, credentialPasswords, eventBus), emailTexts);
    }

    @Test
    @DisplayName("Signup success — creates user, profile, credential, publishes event")
    void signup_success() {
        var data = new SignupService.SignupData("test@example.com", "Str0ng!Pass", "John", "Doe");
        var emailHash = "email-hash";
        var user = User.builder().id(UUID.randomUUID()).email("test@example.com").emailHash(emailHash).status(UserStatus.PENDING).build();
        when(hashService.hash("test@example.com")).thenReturn(emailHash);
        when(users.findByEmailHash(emailHash)).thenReturn(Optional.empty());
        when(users.save(any())).thenReturn(user);
        when(passwordHasher.hash(any())).thenReturn("hashed-pw");

        var result = service.signup(data, Locale.FRENCH);

        assertThat(result.email()).isEqualTo("test@example.com");
        assertThat(result.userId()).isEqualTo(user.getId());
        verify(passwordPolicy).validate("Str0ng!Pass");
        verify(userProfileProvisioning).createProfile(user.getId(), "John", "Doe", "John Doe");
        verify(userRolePort).assignRole(user.getId(), "USER");
        verify(credentialPasswords).save(any(CredentialPassword.class));
        verify(verificationChallenges).save(any(VerificationChallenge.class));
        verify(emails).add("test@example.com", "verify.subject fr", "verify.body fr");
        verify(eventBus).publish(any(UserSignedUpEvent.class));
    }

    @Test
    @DisplayName("Signup with taken email — looks like a new account, and tells only the owner")
    void signup_emailTaken() {
        var data = new SignupService.SignupData("taken@example.com", "Str0ng!Pass", null, null);
        var emailHash = "taken-hash";
        when(hashService.hash("taken@example.com")).thenReturn(emailHash);
        when(users.findByEmailHash(emailHash)).thenReturn(Optional.of(mock(User.class)));

        var result = service.signup(data, Locale.FRENCH);

        assertThat(result.userId()).isNotNull();
        assertThat(result.email()).isEqualTo("taken@example.com");
        assertThat(result.emailVerified()).isFalse();
        verify(passwordHasher).hash("Str0ng!Pass");
        verify(emails).add(eq("taken@example.com"), eq("exists.subject fr"), eq("exists.body fr"));
        verify(users, never()).save(any());
    }

    @Test
    @DisplayName("Signup with null names — creates profile with null displayName")
    void signup_nullNames() {
        var data = new SignupService.SignupData("noname@example.com", "Str0ng!Pass", null, null);
        var emailHash = "noname-hash";
        var user = User.builder().id(UUID.randomUUID()).email("noname@example.com").emailHash(emailHash).status(UserStatus.PENDING).build();
        when(hashService.hash("noname@example.com")).thenReturn(emailHash);
        when(users.findByEmailHash(emailHash)).thenReturn(Optional.empty());
        when(users.save(any())).thenReturn(user);
        when(passwordHasher.hash(any())).thenReturn("hashed-pw");

        service.signup(data, Locale.FRENCH);

        verify(userProfileProvisioning).createProfile(user.getId(), null, null, null);
        verify(userRolePort).assignRole(user.getId(), "USER");
    }

    @ParameterizedTest
    @CsvSource({"PENDING,ACTIVE", "ACTIVE,ACTIVE", "DISABLED,DISABLED"})
    @DisplayName("Verify email — activates a new account, but does not lift a suspension")
    void verifyEmail_success(UserStatus before, UserStatus after) {
        var email = "test@example.com";
        var emailHash = "hash";
        var code = "valid-code";
        var codeHash = "code-hash";
        var user = User.builder().id(UUID.randomUUID()).email(email).emailHash(emailHash).status(before).build();
        var challenge = VerificationChallenge.builder()
                .user(user)
                .challengeType("email_verify")
                .codeHash(codeHash)
                .maxAttempts(5)
                .expiresAt(Instant.now().plusSeconds(86400))
                .build();

        when(hashService.hash(email)).thenReturn(emailHash);
        when(users.findByEmailHash(emailHash)).thenReturn(Optional.of(user));
        when(hashService.hash(code)).thenReturn(codeHash);
        when(verificationChallenges.findByChallengeTypeAndCodeHashAndConsumedAtIsNull("email_verify", codeHash))
                .thenReturn(Optional.of(challenge));

        service.verifyEmail(email, code);

        assertThat(challenge.isConsumed()).isTrue();
        assertThat(user.isEmailVerified()).isTrue();
        assertThat(user.getStatus()).isEqualTo(after);
    }

    @Test
    @DisplayName("Verify email expired code — throws VALIDATION_ERROR")
    void verifyEmail_expired() {
        var email = "test@example.com";
        var code = "expired-code";
        var codeHash = "expired-hash";
        var user = User.builder().id(UUID.randomUUID()).email(email).build();
        var challenge = VerificationChallenge.builder()
                .user(user)
                .codeHash(codeHash)
                .maxAttempts(5)
                .expiresAt(Instant.now().minusSeconds(1))
                .build();

        when(hashService.hash(email)).thenReturn("email-hash");
        when(users.findByEmailHash("email-hash")).thenReturn(Optional.of(user));
        when(hashService.hash(code)).thenReturn(codeHash);
        when(verificationChallenges.findByChallengeTypeAndCodeHashAndConsumedAtIsNull("email_verify", codeHash))
                .thenReturn(Optional.of(challenge));

        assertThatThrownBy(() -> service.verifyEmail(email, code))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("Resend verification — creates new challenge, sends email")
    void resendVerification_success() {
        var email = "test@example.com";
        var emailHash = "hash";
        var user = User.builder().id(UUID.randomUUID()).email(email).emailHash(emailHash).status(UserStatus.PENDING).build();
        when(hashService.hash(email)).thenReturn(emailHash);
        when(users.findByEmailHash(emailHash)).thenReturn(Optional.of(user));

        service.resendVerification(email, Locale.FRENCH);

        verify(verificationChallenges).save(any(VerificationChallenge.class));
        verify(emails).add(email, "verify.subject fr", "verify.body fr");
    }

    @Test
    @DisplayName("Resend verification — a suspended account gets no new code")
    void resendVerification_suspended() {
        var user = User.builder().id(UUID.randomUUID()).status(UserStatus.DISABLED).build();
        when(hashService.hash("test@example.com")).thenReturn("hash");
        when(users.findByEmailHash("hash")).thenReturn(Optional.of(user));

        service.resendVerification("test@example.com", Locale.FRENCH);

        verify(verificationChallenges, never()).save(any());
        verify(emails, never()).add(anyString(), anyString(), anyString());
    }
}
