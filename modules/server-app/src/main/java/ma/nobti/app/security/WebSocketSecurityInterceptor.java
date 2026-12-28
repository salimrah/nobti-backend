package ma.nobti.app.security;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.regex.Pattern;

/**
 * Requires a login on CONNECT and limits what a client can subscribe to. Clients cannot publish.
 * A refused frame answers with a STOMP ERROR and closes the connection.
 */
@Component
@RequiredArgsConstructor
public class WebSocketSecurityInterceptor implements ChannelInterceptor {

    // Exact ids only: the broker would also accept a pattern such as /topic/queues/*.
    private static final Pattern QUEUE_TOPIC = Pattern.compile("/topic/queues/[0-9a-fA-F-]{36}");
    private static final String TURNS = "/queue/turns/";

    private final AccessTokenAuthenticator authenticator;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        var frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        SimpMessageType type = frame == null ? SimpMessageType.OTHER : frame.getMessageType();
        switch (type) {
            case CONNECT -> frame.setUser(authenticator.authenticate(frame.getFirstNativeHeader("Authorization"))
                    .map(user -> new WebSocketUser(user.id().toString()))
                    .orElseThrow(() -> new AccessDeniedException("Login required")));
            case SUBSCRIBE -> {
                if (!canSubscribe(frame.getUser(), frame.getDestination())) {
                    throw new AccessDeniedException("Subscription not allowed");
                }
            }
            case UNSUBSCRIBE, DISCONNECT, HEARTBEAT -> { }
            default -> throw new AccessDeniedException("Clients cannot publish");
        }
        return message;
    }

    private static boolean canSubscribe(Principal user, String destination) {
        return user != null && destination != null
                && (QUEUE_TOPIC.matcher(destination).matches() || destination.equals(TURNS + user.getName()));
    }

    /** The name is the user id. */
    private record WebSocketUser(String getName) implements Principal { }
}
