package ma.nobti.app.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;

/** Live queue updates. Clients only listen; {@link WebSocketSecurityInterceptor} decides who hears what. */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final WebSocketSecurityInterceptor security;
    private final String[] allowedOrigins;

    public WebSocketConfig(WebSocketSecurityInterceptor security,
                           @Value("${app.cors.allowed-origins}") String[] allowedOrigins) {
        this.security = security;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        config.enableSimpleBroker("/topic", "/queue");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOrigins(allowedOrigins)
                .withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(security);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        // The handshake is public, so keep what an anonymous connection can hold small and short.
        registration.setMessageSizeLimit(16 * 1024).setTimeToFirstMessage(10_000);
    }
}
