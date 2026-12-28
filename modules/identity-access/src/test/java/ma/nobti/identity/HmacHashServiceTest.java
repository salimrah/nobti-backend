package ma.nobti.identity;

import ma.nobti.identity.infrastructure.hash.HmacHashService;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HmacHashServiceTest {

    private final HmacHashService hashes = new HmacHashService(key(1));

    @Test
    void dependsOnTheKey() {
        assertThat(hashes.hash("+212600000000")).hasSize(43).isEqualTo(hashes.hash("+212600000000"))
                .isNotEqualTo(new HmacHashService(key(2)).hash("+212600000000"));
    }

    @Test
    void oldHashesCanBeConverted() {
        assertThat(hashes.fromSha256(DigestUtils.sha256Hex("a@example.com"))).isEqualTo(hashes.hash("a@example.com"));
    }

    @Test
    void refusesAShortKey() {
        assertThatThrownBy(() -> new HmacHashService("c2hvcnQ=")).isInstanceOf(IllegalArgumentException.class);
    }

    private static String key(int fill) {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) fill);
        return Base64.getEncoder().encodeToString(key);
    }
}
