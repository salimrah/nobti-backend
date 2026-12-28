package ma.nobti.identity.infrastructure;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.service.WhatsAppGateway;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "otp.providers.whatsapp.active", havingValue = "log")
public class LogTestWhatsAppProvider implements WhatsAppGateway {

    private static final Log log = LogFactory.getLog(LogTestWhatsAppProvider.class);

    /** Only for local development: message bodies contain login codes. */
    @Value("${app.log-message-bodies:false}") boolean logBodies;

    @Override
    public void sendMessage(String phoneNumber, String messageBody) {
        log.info("[TEST] WhatsApp message not sent" + (logBodies ? ": " + messageBody : ""));
    }
}
