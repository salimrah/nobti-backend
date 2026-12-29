package ma.nobti.identity.infrastructure.email;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.service.EmailTexts;
import ma.nobti.shared.domain.Brand;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Map;

/** Reads {@code email.*} from messages*.properties. A language without a file gets English. */
@Component
@RequiredArgsConstructor
public class MessageSourceEmailTexts implements EmailTexts {

    private final MessageSource messages;
    private final Brand brand;

    @Override
    public String get(String key, Map<String, Object> variables, Locale locale) {
        String text = messages.getMessage("email." + key, null, locale).replace("{app}", brand.name());
        for (var variable : variables.entrySet()) {
            text = text.replace("{" + variable.getKey() + "}", String.valueOf(variable.getValue()));
        }
        return text;
    }
}
