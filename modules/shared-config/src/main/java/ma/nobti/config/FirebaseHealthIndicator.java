package ma.nobti.config;

import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

@Component
public class FirebaseHealthIndicator implements HealthIndicator {

    @Override
    public Health health() {
        try {
            FirebaseApp.getInstance();
            FirebaseMessaging.getInstance();
            return Health.up()
                    .withDetail("firebase", "connected")
                    .withDetail("messaging", "available")
                    .build();
        } catch (IllegalStateException e) {
            // Push is optional for serving traffic: report UNKNOWN so the aggregate health stays UP
            // (and a missing/misconfigured Firebase does not take the service out of rotation).
            return Health.unknown()
                    .withDetail("firebase", "not initialized")
                    .withDetail("error", e.getMessage())
                    .withDetail("hint", "Set NOTIFICATION_PROVIDER=fcm and FIREBASE_CREDENTIALS_B64")
                    .build();
        } catch (Exception e) {
            return Health.down()
                    .withDetail("firebase", "error")
                    .withDetail("error", e.getMessage())
                    .build();
        }
    }
}
