package ma.nobti.identity.domain.service;

import java.util.Locale;
import java.util.Map;

/** The words of the emails about an account, in the language of the reader. */
public interface EmailTexts {

    /** @param key such as {@code verify.subject} or {@code verify.body} */
    String get(String key, Map<String, Object> variables, Locale locale);
}
