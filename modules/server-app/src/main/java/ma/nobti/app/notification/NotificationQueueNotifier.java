package ma.nobti.app.notification;

import lombok.RequiredArgsConstructor;
import ma.nobti.notification.domain.port.NotificationPort;
import ma.nobti.queue.domain.port.service.QueueNotificationPort;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Queue notifications now go through the notification subsystem, so every turn/wait/waitlist
 * message is recorded, auditable and visible in the in-app inbox. Delivery is push via the
 * provider-neutral gateway.
 */
@Component
@RequiredArgsConstructor
public class NotificationQueueNotifier implements QueueNotificationPort {

    private final NotificationPort notifications;

    @Override
    public void notifyTurnStart(UUID clientId, UUID providerId, int position, String reference) {
        send(clientId, "queue.turn_start", 2,
                "It's your turn!",
                "It's your turn at the service provider. Please arrive within 5 minutes.",
                Map.of("type", "turn_start", "providerId", providerId.toString(), "position", position),
                "queue.turn:" + clientId + ":" + reference);
    }

    @Override
    public void notifyEstimatedWait(UUID clientId, UUID providerId, int estimatedWaitMinutes, String reference) {
        // The type also chooses the text in notification_template.
        send(clientId, estimatedWaitMinutes > 0 ? "queue.estimated_wait" : "queue.turn_soon", 1,
                "Queue update",
                estimatedWaitMinutes > 0
                        ? "Estimated wait: " + estimatedWaitMinutes + " min."
                        : "It's almost your turn.",
                Map.of("type", "estimated_wait", "providerId", providerId.toString(),
                        "minutes", estimatedWaitMinutes),
                "queue.wait:" + clientId + ":" + reference);
    }

    @Override
    public void notifyWaitlistOpen(UUID clientId, UUID providerId, String reference) {
        send(clientId, "queue.waitlist_open", 2,
                "A spot is open",
                "The queue you were waiting for is now open. Join now!",
                Map.of("type", "waitlist_open", "providerId", providerId.toString()),
                "queue.waitlist:" + clientId + ":" + reference);
    }

    private void send(UUID userId, String type, int priority, String title, String body,
                      Map<String, Object> data, String dedupeKey) {
        notifications.send(new NotificationPort.Command(
                userId, type, NotificationPort.Category.TRANSACTIONAL, priority,
                title, body, data, dedupeKey, null,
                Set.of(NotificationPort.Channel.PUSH), null, null));
    }
}
