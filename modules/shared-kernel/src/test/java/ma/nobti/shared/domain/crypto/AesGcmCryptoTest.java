package ma.nobti.shared.domain.crypto;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AesGcmCryptoTest {

    private static final String OLD = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String NEW = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=";

    @Test
    void valuesStayReadableAcrossAKeyChange() {
        AesGcmCrypto.init(1, Map.of(1, OLD));
        String versioned = AesGcmCrypto.encrypt("a@example.com");
        String beforeVersions = versioned.substring("v1:".length());

        AesGcmCrypto.init(2, Map.of(1, OLD, 2, NEW));

        assertThat(AesGcmCrypto.decrypt(versioned)).isEqualTo("a@example.com");
        assertThat(AesGcmCrypto.decrypt(beforeVersions)).isEqualTo("a@example.com");
        String current = AesGcmCrypto.encrypt("a@example.com");
        assertThat(current).startsWith("v2:");

        AesGcmCrypto.init(2, Map.of(2, NEW));
        assertThat(AesGcmCrypto.decrypt(current)).isEqualTo("a@example.com");
        assertThatThrownBy(() -> AesGcmCrypto.decrypt(versioned)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void needsTheCurrentKey() {
        assertThatThrownBy(() -> AesGcmCrypto.init(2, Map.of(1, OLD))).isInstanceOf(IllegalArgumentException.class);
    }
}
