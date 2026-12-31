package ma.nobti.identity.application.service;

import ma.nobti.identity.application.port.TokenPort;
import ma.nobti.identity.domain.port.UserRolePort;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.ParameterizedTest;
import ma.nobti.shared.domain.model.UserStatus;
import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.domain.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginCompletionServiceTest {

    @Mock TokenPort tokens;
    @Mock TotpService totpService;
    @Mock UserRolePort userRolePort;
    @InjectMocks LoginCompletionService service;

    private final User user = User.builder().id(UUID.randomUUID()).status(UserStatus.ACTIVE).build();

    @Test
    void adminWithTotpGetsAChallengeInsteadOfTokens() {
        when(totpService.isEnabled(user.getId())).thenReturn(true);
        when(userRolePort.findRolesByUserId(user.getId())).thenReturn(Set.of("USER", "ADMIN"));
        when(tokens.issueMfaToken(user)).thenReturn("mfa");

        AuthToken result = service.complete(user, null);

        assertThat(result.mfaRequired()).isTrue();
        assertThat(result.accessToken()).isNull();
        verify(tokens, never()).issueForUser(any(), any());
    }

    @Test
    void otherUsersGetTokens() {
        AuthToken issued = new AuthToken("a", "r", 900, false);
        when(tokens.issueForUser(user, null)).thenReturn(issued);

        assertThat(service.complete(user, null)).isSameAs(issued);
    }

    /** An authenticator holding a TokenPort could issue tokens without the second factor. */
    @Test
    void authenticatorsCannotIssueTokensThemselves() {
        for (Class<?> type : List.of(PasswordAuthenticator.class, OtpAuthenticator.class, SocialAuthenticator.class)) {
            assertThat(Arrays.stream(type.getDeclaredFields()).<Class<?>>map(Field::getType))
                    .as(type.getSimpleName())
                    .contains(LoginCompletionService.class)
                    .doesNotContain(TokenPort.class);
        }
    }

    @ParameterizedTest
    @EnumSource(value = UserStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void inactiveAccountsGetNoTokens(UserStatus status) {
        User inactive = User.builder().id(UUID.randomUUID()).status(status).build();

        assertThatThrownBy(() -> service.complete(inactive, null)).isInstanceOf(ValidationException.class);
        verifyNoInteractions(tokens);
    }
}
