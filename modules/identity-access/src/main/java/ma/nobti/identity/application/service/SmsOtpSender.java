package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.OtpSender;
import ma.nobti.identity.domain.port.OtpTemplateEngine;
import ma.nobti.identity.domain.port.SmsGateway;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.OtpChannel;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SmsOtpSender implements OtpSender {

    private static final Logger log = LoggerFactory.getLogger(SmsOtpSender.class);
    private final SmsGateway smsGateway;
    private final OtpTemplateEngine otpTemplateEngine;

    @Override
    public OtpChannel channel() {
        return OtpChannel.SMS;
    }

    @Override
    public void sendOtp(String destination, String code, Locale locale) {
        Map<String, Object> variables = Map.of("code", code);
        String body = otpTemplateEngine.render("otp", variables, locale);
        smsGateway.sendSms(destination, body);
    }

}

