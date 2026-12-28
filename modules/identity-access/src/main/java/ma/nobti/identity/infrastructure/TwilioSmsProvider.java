package ma.nobti.identity.infrastructure;

import com.twilio.rest.api.v2010.account.Message;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import ma.nobti.config.ResilienceConfig;
import ma.nobti.identity.domain.service.SmsGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "otp.providers.sms.active", havingValue = "twilio")
@RequiredArgsConstructor
public class TwilioSmsProvider implements SmsGateway {

    @Value("${otp.providers.sms.from:}") String smsFrom;

    @Override
    @CircuitBreaker(name = ResilienceConfig.EXTERNAL_SERVICE)
    @Retry(name = ResilienceConfig.EXTERNAL_SERVICE)
    public void sendSms(String toPhoneNumber, String messageBody) {
        Message.creator(
                new com.twilio.type.PhoneNumber(toPhoneNumber),
                new com.twilio.type.PhoneNumber(smsFrom),
                        messageBody)
        .create();
    }
}
