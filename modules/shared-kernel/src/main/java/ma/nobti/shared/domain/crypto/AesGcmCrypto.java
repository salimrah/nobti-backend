package ma.nobti.shared.domain.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * AES-256-GCM encryption for personal data (email, phone, second factor).
 *
 * <p>A value is stored as {@code v<key version>:<base64>}. Values without a version were written before
 * there were versions, with key 1. To change the key, configure the new one with the next version and keep
 * the old one as a previous key for one start of the application, which re-encrypts everything.
 */
public final class AesGcmCrypto {

    private static final SecureRandom RAND = new SecureRandom();

    private record Keys(int current, Map<Integer, SecretKeySpec> byVersion) {}

    private static volatile Keys keys;

    private AesGcmCrypto() {}

    public static void init(int currentVersion, Map<Integer, String> base64Keys) {
        Map<Integer, SecretKeySpec> byVersion = new HashMap<>();
        base64Keys.forEach((version, base64) -> {
            byte[] key = Base64.getDecoder().decode(base64);
            if (key.length != 32) throw new IllegalArgumentException("PII key must be 32 bytes");
            byVersion.put(version, new SecretKeySpec(key, "AES"));
        });
        if (!byVersion.containsKey(currentVersion)) {
            throw new IllegalArgumentException("No PII key with version " + currentVersion);
        }
        keys = new Keys(currentVersion, Map.copyOf(byVersion));
    }

    /** What values written with the current key start with. */
    public static String currentPrefix() {
        return "v" + keys.current() + ":";
    }

    public static String encrypt(String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[12];
            RAND.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(keys.current()), new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = Arrays.copyOf(iv, iv.length + ct.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return currentPrefix() + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt", e);
        }
    }

    public static String decrypt(String stored) {
        if (stored == null) return null;
        try {
            int separator = stored.indexOf(':'); // not part of the base64 alphabet
            int version = separator < 0 ? 1 : Integer.parseInt(stored.substring(1, separator));
            byte[] data = Base64.getDecoder().decode(stored.substring(separator + 1));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(version), new GCMParameterSpec(128, data, 0, 12));
            return new String(cipher.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("Could not decrypt", e);
        }
    }

    private static SecretKeySpec key(int version) {
        SecretKeySpec key = keys.byVersion().get(version);
        if (key == null) throw new IllegalStateException("No PII key with version " + version);
        return key;
    }
}
