package ma.nobti.identity.infrastructure;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.service.SmsGateway;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "otp.providers.sms.active", havingValue = "log")
public class LogTestSmsProvider implements SmsGateway {

    private static final Log log = LogFactory.getLog(LogTestSmsProvider.class);

    /** Only for local development: message bodies contain login codes. */
    @Value("${app.log-message-bodies:false}") boolean logBodies;

    @Override
    public void sendSms(String toPhoneNumber, String messageBody) {
        log.info("[TEST] SMS not sent" + (logBodies ? ": " + messageBody : ""));
    }
}
