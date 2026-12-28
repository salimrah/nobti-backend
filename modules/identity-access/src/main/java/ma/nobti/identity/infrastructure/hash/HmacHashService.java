package ma.nobti.identity.infrastructure.hash;

import ma.nobti.identity.domain.service.HashService;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.codec.digest.HmacAlgorithms;
import org.apache.commons.codec.digest.HmacUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Base64;

/**
 * HMAC with a secret key. There are few enough phone numbers to try them all against a plain hash.
 *
 * <p>The input is the SHA-256 value that was stored before, so old rows can be converted without knowing
 * what they stand for. The result has 43 characters, the old values have 64.
 */
@Component
public class HmacHashService implements HashService {

    private final byte[] key;

    public HmacHashService(@Value("${security.pii.hash-secret-b64}") String secretB64) {
        key = Base64.getDecoder().decode(secretB64);
        if (key.length < 32) {
            throw new IllegalArgumentException("SECURITY_HASH_SECRET_B64 must be at least 32 bytes");
        }
    }

    @Override
    public String hash(String input) {
        return fromSha256(DigestUtils.sha256Hex(input));
    }

    public String fromSha256(String sha256Hex) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(new HmacUtils(HmacAlgorithms.HMAC_SHA_256, key).hmac(sha256Hex));
    }
}
