package ma.nobti.provider.infra.listener;

import java.util.List;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import lombok.RequiredArgsConstructor;
import ma.nobti.notification.domain.port.NotificationPort;
import ma.nobti.provider.domain.event.ProviderStatusChangedEvent;
import ma.nobti.provider.domain.model.ProviderStatus;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * Provider approval/rejection becomes a first-class notification (inbox + push) through the
 * notification module instead of calling Firebase directly.
 */
@Component
@RequiredArgsConstructor
public class ProviderNotificationListener implements EventTaskHandler<ProviderStatusChangedEvent> {

    private final NotificationPort notifications;

    @Override
    public String name() {
        return "provider-status-notification";
    }

    @Override
    public List<Class<? extends ProviderStatusChangedEvent>> types() {
        return List.of(ProviderStatusChangedEvent.class);
    }

    @Override
    public void handle(ProviderStatusChangedEvent event) {
        if (event.newStatus() != ProviderStatus.ACTIVE && event.newStatus() != ProviderStatus.REJECTED) {
            return;
        }
        String title;
        String body;
        if (event.newStatus() == ProviderStatus.ACTIVE) {
            title = "Profile Approved!";
            body = "Your provider profile has been approved. You can now start managing your queue.";
        } else {
            title = "Profile Not Approved";
            body = "Your provider profile was not approved. Please contact support for more information.";
        }

        notifications.send(new NotificationPort.Command(
                event.userId(),
                // The type also chooses the text in notification_template.
                event.newStatus() == ProviderStatus.ACTIVE ? "provider.approved" : "provider.rejected",
                NotificationPort.Category.TRANSACTIONAL,
                2,
                title,
                body,
                Map.of("status", event.newStatus().name(),
                        "providerId", event.providerId().toString()),
                "provider.status:" + event.eventId(),
                null,
                Set.of(NotificationPort.Channel.PUSH),
                null,
                null));
    }
}
