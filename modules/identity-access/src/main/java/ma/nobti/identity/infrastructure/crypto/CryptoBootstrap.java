package ma.nobti.identity.infrastructure.crypto;

import jakarta.annotation.PostConstruct;
import ma.nobti.shared.domain.crypto.AesGcmCrypto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class CryptoBootstrap {

    @Value("${security.pii.secret-b64}")
    private String secretB64;

    @Value("${security.pii.key-version:1}")
    private int keyVersion;

    /** {@code version:key}, separated by commas. */
    @Value("${security.pii.previous-keys:}")
    private String previousKeys;

    @PostConstruct
    public void init() {
        Map<Integer, String> keys = new HashMap<>();
        for (String entry : previousKeys.split(",")) {
            if (!entry.isBlank()) {
                String[] parts = entry.trim().split(":", 2);
                keys.put(Integer.parseInt(parts[0]), parts[1]);
            }
        }
        keys.put(keyVersion, secretB64);
        AesGcmCrypto.init(keyVersion, keys);
    }
}
