package ma.nobti.identity;

import ma.nobti.identity.infrastructure.config.JwtTokenProperties;
import ma.nobti.identity.infrastructure.crypto.JwtKeyManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class JwtKeyManagerTest {

    @Test
    @DisplayName("Old signing keys are retired so a rotated key stops validating new tokens")
    void retainsOnlyRecentKeys() {
        JwtKeyManager keyManager = new JwtKeyManager(new JwtTokenProperties());

        assertThat(keyManager.allPublicKeys()).hasSize(1);

        keyManager.rotate();
        assertThat(keyManager.allPublicKeys()).hasSize(2);

        keyManager.rotate();
        keyManager.rotate();
        // Bounded: current + one previous key only.
        assertThat(keyManager.allPublicKeys()).hasSize(2);
    }

    @Test
    @DisplayName("Configured RSA key is used as-is and is not rotated or regenerated")
    void usesConfiguredKeyAndSkipsRotation() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();

        JwtTokenProperties props = new JwtTokenProperties();
        props.jwt.rsaPrivateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        props.jwt.rsaPublicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());

        JwtKeyManager keyManager = new JwtKeyManager(props);

        assertThat(keyManager.allPublicKeys()).hasSize(1);
        assertThat(keyManager.currentPrivateKey()).isEqualTo(pair.getPrivate());
        assertThat(keyManager.currentPublicKey()).isEqualTo(pair.getPublic());

        String kid = keyManager.getCurrentKid();
        keyManager.rotate(); // no-op: key is supplied by configuration

        assertThat(keyManager.getCurrentKid()).isEqualTo(kid);
        assertThat(keyManager.allPublicKeys()).hasSize(1);
        assertThat(keyManager.currentPrivateKey()).isEqualTo(pair.getPrivate());
    }

    @Test
    @DisplayName("PEM-wrapped configured keys are accepted")
    void acceptsPemEncodedKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();

        JwtTokenProperties props = new JwtTokenProperties();
        props.jwt.rsaPrivateKey = pem("PRIVATE KEY", pair.getPrivate().getEncoded());
        props.jwt.rsaPublicKey = pem("PUBLIC KEY", pair.getPublic().getEncoded());

        JwtKeyManager keyManager = new JwtKeyManager(props);

        assertThat(keyManager.currentPrivateKey()).isEqualTo(pair.getPrivate());
        assertThat(keyManager.allPublicKeys()).hasSize(1);
    }

    @Test
    @DisplayName("Saved keys are used again after a restart, and rotation retires the oldest")
    void keepsKeysAcrossRestarts(@TempDir Path directory) throws Exception {
        JwtTokenProperties props = new JwtTokenProperties();
        props.jwt.keyStorePath = directory.resolve("keys.json").toString();

        JwtKeyManager keyManager = new JwtKeyManager(props);
        for (int i = 0; i < 5; i++) {
            keyManager.rotate();
            JwtKeyManager restarted = new JwtKeyManager(props);

            assertThat(restarted.getCurrentKid()).isEqualTo(keyManager.getCurrentKid());
            assertThat(restarted.currentPrivateKey()).isEqualTo(keyManager.currentPrivateKey());
            assertThat(restarted.allPublicKeys()).containsExactlyInAnyOrderElementsOf(keyManager.allPublicKeys());

            var newest = restarted.currentPublicKey();
            restarted.rotate();
            assertThat(restarted.allPublicKeys()).hasSize(2).contains(newest);
            keyManager = restarted;
        }
        try (var files = Files.list(directory)) {
            assertThat(files.map(file -> file.getFileName().toString()))
                    .containsExactlyInAnyOrder("keys.json", "keys.json.current");
        }
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(directory.resolve("keys.json"))))
                .isEqualTo("rw-------");
    }

    private static String pem(String label, byte[] der) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der);
        return "-----BEGIN " + label + "-----\n" + body + "\n-----END " + label + "-----";
    }
}
