package ma.nobti.app.notification;

import lombok.RequiredArgsConstructor;
import ma.nobti.notification.domain.model.Notification;
import ma.nobti.notification.domain.model.NotificationChannel;
import ma.nobti.notification.domain.model.NotificationDelivery;
import ma.nobti.notification.domain.port.NotificationChannelPort;
import ma.nobti.notification.domain.port.NotificationDeliveryException;
import ma.nobti.shared.domain.exception.PushDeliveryException;
import ma.nobti.shared.domain.exception.PushDisabledException;
import ma.nobti.shared.domain.port.FcmTokenQueryPort;
import ma.nobti.shared.domain.port.PushGateway;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Push channel adapter: resolves the tokens of the user's phones and sends through the provider-neutral
 * {@link PushGateway} (FCM today, another provider later).
 */
@Component
@RequiredArgsConstructor
public class PushNotificationChannel implements NotificationChannelPort {

    private final PushGateway pushGateway;
    private final FcmTokenQueryPort tokens;

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.PUSH;
    }

    @Override
    public void send(Notification notification, NotificationDelivery delivery) {
        List<String> phones = tokens.findFcmTokensByUserId(notification.getUserId());
        if (phones.isEmpty()) {
            throw new NotificationDeliveryException(true, false, "No push token for user", null);
        }
        boolean delivered = false;
        PushDeliveryException problem = null;
        for (String token : phones) {
            try {
                pushGateway.send(token, notification.getTitle(), notification.getBody(),
                        asStringMap(notification.getData()));
                delivered = true;
            } catch (PushDisabledException e) {
                throw new NotificationDeliveryException(false, false, e.getMessage(), e);
            } catch (PushDeliveryException e) {
                if (e.isInvalidToken()) {
                    tokens.invalidateToken(token);
                }
                // Another try helps only against a problem that is not the phone's own.
                if (problem == null || problem.isInvalidToken()) {
                    problem = e;
                }
            }
        }
        // A new try would send it twice to the phones that have it.
        if (!delivered) {
            throw new NotificationDeliveryException(problem.isInvalidToken(), !problem.isInvalidToken(),
                    problem.getMessage(), problem);
        }
    }

    private static Map<String, String> asStringMap(Map<String, Object> data) {
        Map<String, String> out = new HashMap<>();
        if (data != null) {
            data.forEach((key, value) -> {
                if (key != null && value != null) {
                    out.put(key, String.valueOf(value));
                }
            });
        }
        return out;
    }
}
