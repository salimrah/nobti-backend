package ma.nobti.app.security;

import ma.nobti.shared.domain.user.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;

import java.security.Principal;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WebSocketSecurityInterceptorTest {

    private static final UUID USER = UUID.randomUUID();

    private final AccessTokenAuthenticator authenticator = mock(AccessTokenAuthenticator.class);
    private final WebSocketSecurityInterceptor interceptor = new WebSocketSecurityInterceptor(authenticator);

    private StompHeaderAccessor send(StompCommand command, String destination, Principal user) {
        var frame = StompHeaderAccessor.create(command);
        frame.setLeaveMutable(true);
        frame.setDestination(destination);
        frame.setUser(user);
        frame.setNativeHeader("Authorization", "Bearer token");
        interceptor.preSend(MessageBuilder.createMessage(new byte[0], frame.getMessageHeaders()), null);
        return frame;
    }

    private Principal connect() {
        when(authenticator.authenticate("Bearer token"))
                .thenReturn(Optional.of(new UserPrincipal(USER, null, null, Set.of())));
        return send(StompCommand.CONNECT, null, null).getUser();
    }

    @Test
    void connectNeedsAValidToken() {
        when(authenticator.authenticate(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> send(StompCommand.CONNECT, null, null)).isInstanceOf(AccessDeniedException.class);
        assertThat(connect().getName()).isEqualTo(USER.toString());
    }

    @Test
    void allowsQueuesAndOwnTurns() {
        Principal user = connect();
        send(StompCommand.SUBSCRIBE, "/topic/queues/" + UUID.randomUUID(), user);
        send(StompCommand.SUBSCRIBE, "/queue/turns/" + USER, user);
        send(StompCommand.UNSUBSCRIBE, null, user);
        send(StompCommand.DISCONNECT, null, user);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/topic/queues/*", "/topic/**", "/queue/turns/*", "/user/queue/turns",
            "/queue/turns/00000000-0000-0000-0000-000000000000"})
    void refusesOtherSubscriptions(String destination) {
        Principal user = connect();
        assertThatThrownBy(() -> send(StompCommand.SUBSCRIBE, destination, user))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void refusesToSubscribeWithoutALogin() {
        assertThatThrownBy(() -> send(StompCommand.SUBSCRIBE, "/topic/queues/" + UUID.randomUUID(), null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @EnumSource(value = StompCommand.class, names = {"SEND", "ACK", "NACK", "BEGIN", "COMMIT", "ABORT"})
    void refusesToPublish(StompCommand command) {
        Principal user = connect();
        assertThatThrownBy(() -> send(command, "/topic/queues/" + UUID.randomUUID(), user))
                .isInstanceOf(AccessDeniedException.class);
    }
}
