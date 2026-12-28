package ma.nobti.identity.infrastructure.email;

import ma.nobti.identity.domain.service.EmailSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/** Selected with {@code EMAIL_PROVIDER=sendgrid}. */
@Component
@ConditionalOnProperty(name = "email.provider", havingValue = "sendgrid")
public class SendGridEmailSender implements EmailSender {

    private static final int TIMEOUT_MS = 5_000;

    private final RestClient client;
    private final String from;

    public SendGridEmailSender(@Value("${email.from:noreply@noba.ma}") String from,
                               @Value("${sendgrid.api-key:}") String apiKey,
                               @Value("${sendgrid.url:https://api.sendgrid.com}") String url) {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("EMAIL_PROVIDER=sendgrid needs SENDGRID_API_KEY");
        }
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(TIMEOUT_MS);
        requests.setReadTimeout(TIMEOUT_MS);
        this.client = RestClient.builder().requestFactory(requests).baseUrl(url)
                .defaultHeaders(headers -> headers.setBearerAuth(apiKey)).build();
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String body) {
        String contentType = body.trim().startsWith("<") ? "text/html" : "text/plain";
        try {
            client.post().uri("/v3/mail/send").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "personalizations", List.of(Map.of("to", List.of(Map.of("email", to)))),
                            "from", Map.of("email", from),
                            "subject", subject,
                            "content", List.of(Map.of("type", contentType, "value", body))))
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("SendGrid rejected the email: " + e.getStatusCode(), e);
        }
    }
}
