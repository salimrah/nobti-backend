package ma.nobti.app.notification;

import ma.nobti.identity.infrastructure.email.MessageSourceEmailTexts;
import ma.nobti.shared.domain.Brand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** With the real files. */
class EmailTextsTest {

    private final MessageSourceEmailTexts texts = texts();

    private static MessageSourceEmailTexts texts() {
        var messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return new MessageSourceEmailTexts(messages, new Brand("TestName", "example.com"));
    }

    private String get(String key, String language) {
        return texts.get(key, Map.of("code", "A1B2"), Locale.of(language));
    }

    @ParameterizedTest
    @ValueSource(strings = {"otp.subject", "verify.subject", "verify.body", "exists.subject", "exists.body",
            "reset.subject", "reset.body"})
    void isWrittenInEveryLanguage(String key) {
        Set<String> all = new HashSet<>();
        for (String language : List.of("en", "fr", "es", "ar")) {
            String text = get(key, language);
            assertThat(text).doesNotContain("{", "\\n");
            if (!key.equals("reset.body")) {
                assertThat(text).contains("TestName");
            }
            if (key.equals("verify.body") || key.equals("reset.body")) {
                assertThat(text).contains("A1B2");
            }
            all.add(text);
        }
        assertThat(all).hasSize(4);
    }

    @Test
    void anotherLanguageGetsEnglish() {
        assertThat(get("reset.subject", "de")).isEqualTo("Reset your TestName password");
    }
}
