package ma.nobti.identity.infrastructure.email;

import ma.nobti.identity.domain.service.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "email.provider", havingValue = "log")
public class NoOpEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(NoOpEmailSender.class);

    /** Only for local development: message bodies contain login codes. */
    @Value("${app.log-message-bodies:false}") boolean logBodies;

    @Override
    public void send(String to, String subject, String body) {
        log.info("[TEST] Email not sent, subject: {}{}", subject, logBodies ? ", body: " + body : "");
    }
}
