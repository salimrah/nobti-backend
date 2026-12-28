package ma.nobti.shared.domain;

import java.text.Normalizer;
import java.util.Locale;

/** The product name that users see. It is set once, with {@code app.name} ({@code APP_NAME}). */
public record Brand(String name) {

    // Gift card codes are stored in 20 characters, and 10 of them follow the prefix.
    private static final int MAX_PREFIX = 10;

    public Brand {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("app.name must not be empty");
        }
        name = name.trim();
    }

    /** The name in capitals, only A-Z and 0-9, for the start of codes that users type. */
    public String codePrefix() {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD)
                .toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (plain.isEmpty()) {
            return "CODE";
        }
        return plain.substring(0, Math.min(plain.length(), MAX_PREFIX));
    }
}
