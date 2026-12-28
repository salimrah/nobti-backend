package ma.nobti.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;

/**
 * Firebase for push notifications ({@code NOTIFICATION_PROVIDER=fcm}). The service account key comes from
 * {@code FIREBASE_CREDENTIALS_B64}, or in development from {@code serviceAccountKey.json} on the classpath.
 */
@Configuration
@ConditionalOnProperty(name = "app.notification.provider", havingValue = "fcm")
public class FirebaseConfig {

    @Bean
    public FirebaseApp firebaseApp(@Value("${app.firebase.credentials-b64:}") String credentialsB64) throws IOException {
        if (!FirebaseApp.getApps().isEmpty()) {
            return FirebaseApp.getInstance();
        }
        try (InputStream key = serviceAccountKey(credentialsB64)) {
            return FirebaseApp.initializeApp(FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(key))
                    .setConnectTimeout(5_000)
                    .setReadTimeout(10_000)
                    .build());
        }
    }

    @Bean
    public FirebaseMessaging firebaseMessaging(FirebaseApp firebaseApp) {
        return FirebaseMessaging.getInstance(firebaseApp);
    }

    private static InputStream serviceAccountKey(String credentialsB64) throws IOException {
        if (!credentialsB64.isBlank()) {
            return new ByteArrayInputStream(Base64.getMimeDecoder().decode(credentialsB64.trim()));
        }
        ClassPathResource file = new ClassPathResource("serviceAccountKey.json");
        if (!file.exists()) {
            throw new IllegalStateException("NOTIFICATION_PROVIDER=fcm needs FIREBASE_CREDENTIALS_B64");
        }
        return file.getInputStream();
    }
}
