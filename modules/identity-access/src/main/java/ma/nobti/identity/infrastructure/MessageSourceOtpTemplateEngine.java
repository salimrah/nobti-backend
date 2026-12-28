package ma.nobti.identity.infrastructure;

import ma.nobti.shared.domain.Brand;
import ma.nobti.identity.domain.service.OtpTemplateEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.MessageSource;
import org.springframework.context.support.MessageSourceAccessor;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "otp.template.provider", havingValue = "messagesource", matchIfMissing = true)
public class MessageSourceOtpTemplateEngine implements OtpTemplateEngine {

    private static final Logger log = LoggerFactory.getLogger(MessageSourceOtpTemplateEngine.class);
    private static final String FALLBACK_EN = "Your {app} verification code: {code}";

    private final MessageSourceAccessor messages;
    private final Brand brand;

    public MessageSourceOtpTemplateEngine(MessageSource messageSource, Brand brand) {
        this.brand = brand;
        this.messages = new MessageSourceAccessor(messageSource);
    }

    @Override
    public String render(String templateName, Map<String, Object> variables, Locale locale) {
        String key = "otp.template." + templateName;
        String template;
        try {
            template = messages.getMessage(key, locale);
        } catch (Exception e) {
            log.warn("No message found for key '{}' in locale '{}', using fallback", key, locale);
            template = FALLBACK_EN;
        }
        return apply(template, variables, brand);
    }

    static String apply(String template, Map<String, Object> variables, Brand brand) {
        if (template == null) return null;
        template = template.replace("{app}", brand.name()).replace("{domain}", brand.domain());
        if (variables == null) return template;
        for (Map.Entry<String, Object> entry : variables.entrySet()) {
            template = template.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
        }
        return template;
    }
}
