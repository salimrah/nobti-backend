package ma.nobti.identity.infra.whatsapp;

import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import ma.nobti.config.ResilienceConfig;
import ma.nobti.identity.domain.service.WhatsAppGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "otp.providers.whatsapp.active", havingValue = "twilio")
public class TwilioWhatsAppProvider implements WhatsAppGateway {

    @Value("${otp.providers.whatsapp.from:}") String whatsappFrom;

    @Override
    @CircuitBreaker(name = ResilienceConfig.EXTERNAL_SERVICE)
    @Retry(name = ResilienceConfig.EXTERNAL_SERVICE)
    public void sendMessage(String toPhoneNumber, String messageBody) {
        Message.creator(
                new PhoneNumber("whatsapp:" + toPhoneNumber.replace("whatsapp:", "")),
                new PhoneNumber(whatsappFrom),
                messageBody
        ).create();
    }
}