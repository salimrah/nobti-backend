package ma.nobti.identity;

import ma.nobti.identity.infrastructure.MessageSourceOtpTemplateEngine;
import ma.nobti.shared.domain.Brand;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MessageSourceOtpTemplateEngineTest {

    private final StaticMessageSource messages = new StaticMessageSource();
    private final MessageSourceOtpTemplateEngine engine =
            new MessageSourceOtpTemplateEngine(messages, new Brand("TestName", "example.com"));

    @Test
    void fillsInTheProductNameAndTheCode() {
        messages.addMessage("otp.template.otp", Locale.FRENCH, "Votre code {app} ({domain}) : {code}");

        assertThat(engine.render("otp", Map.of("code", "123456"), Locale.FRENCH))
                .isEqualTo("Votre code TestName (example.com) : 123456");
    }

    @Test
    void theFallbackTextNamesTheProductToo() {
        assertThat(engine.render("missing", Map.of("code", "123456"), Locale.ENGLISH))
                .isEqualTo("Your TestName verification code: 123456");
    }
}
