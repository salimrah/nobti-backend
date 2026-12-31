package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.EmailSender;
import ma.nobti.identity.domain.port.EmailTexts;
import ma.nobti.identity.domain.port.OtpSender;
import ma.nobti.identity.domain.port.OtpTemplateEngine;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.OtpChannel;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class EmailOtpSender implements OtpSender {

    private static final Logger log = LoggerFactory.getLogger(EmailOtpSender.class);
    private final EmailSender emailSender;
    private final OtpTemplateEngine otpTemplateEngine;
    private final EmailTexts emailTexts;

    @Override
    public OtpChannel channel() {
        return OtpChannel.EMAIL;
    }

    @Override
    public void sendOtp(String destination, String code, Locale locale) {
        Map<String, Object> variables = Map.of("code", code);
        String body = otpTemplateEngine.render("otp-email", variables, locale);
        emailSender.send(destination, emailTexts.get("otp.subject", Map.of(), locale), body);
    }
}
