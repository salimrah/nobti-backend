package ma.nobti.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import ma.nobti.identity.infrastructure.email.SendGridEmailSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SendGridEmailSenderTest {

    private final AtomicReference<byte[]> body = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private volatile int status = 202;
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v3/mail/send", exchange -> {
            body.set(exchange.getRequestBody().readAllBytes());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private SendGridEmailSender sender() {
        return new SendGridEmailSender("noreply@example.com", "test-key",
                "http://localhost:" + server.getAddress().getPort());
    }

    @Test
    void sendsTheEmail() throws IOException {
        sender().send("user@example.com", "Hi \"you\"", "Line 1\nLine 2");

        var json = new ObjectMapper().readTree(body.get());
        assertThat(authorization.get()).isEqualTo("Bearer test-key");
        assertThat(json.at("/personalizations/0/to/0/email").asText()).isEqualTo("user@example.com");
        assertThat(json.at("/from/email").asText()).isEqualTo("noreply@example.com");
        assertThat(json.at("/subject").asText()).isEqualTo("Hi \"you\"");
        assertThat(json.at("/content/0/type").asText()).isEqualTo("text/plain");
        assertThat(json.at("/content/0/value").asText()).isEqualTo("Line 1\nLine 2");
    }

    @Test
    void reportsARejectedEmail() {
        status = 401;

        assertThatThrownBy(() -> sender().send("user@example.com", "Hi", "Body"))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining("user@example.com");
    }

    @Test
    void needsAnApiKey() {
        assertThatThrownBy(() -> new SendGridEmailSender("a@example.com", " ", "http://localhost"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("SENDGRID_API_KEY");
    }
}
