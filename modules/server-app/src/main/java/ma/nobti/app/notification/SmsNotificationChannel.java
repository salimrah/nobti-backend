package ma.nobti.app.notification;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.service.SmsGateway;
import ma.nobti.notification.domain.model.Notification;
import ma.nobti.notification.domain.model.NotificationChannel;
import ma.nobti.notification.domain.model.NotificationDelivery;
import ma.nobti.notification.domain.port.NotificationChannelPort;
import ma.nobti.notification.domain.port.NotificationDeliveryException;
import ma.nobti.notification.domain.port.NotificationRecipientPort;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SmsNotificationChannel implements NotificationChannelPort {

    private final SmsGateway smsGateway;
    private final NotificationRecipientPort recipients;

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.SMS;
    }

    @Override
    public void send(Notification notification, NotificationDelivery delivery) {
        String to = recipients.phone(notification.getUserId())
                .orElseThrow(() -> new NotificationDeliveryException(true, false, "No phone for user", null));
        try {
            smsGateway.sendSms(to, notification.getTitle() + ": " + notification.getBody());
        } catch (Exception e) {
            throw new NotificationDeliveryException(false, true, e.getMessage(), e);
        }
    }
}
