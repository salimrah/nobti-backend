package ma.nobti.notification.application.service;

import org.springframework.transaction.support.TransactionTemplate;
import lombok.RequiredArgsConstructor;
import ma.nobti.notification.domain.model.Notification;
import ma.nobti.notification.domain.model.NotificationDelivery;
import ma.nobti.notification.domain.model.NotificationEvent;
import ma.nobti.notification.domain.model.NotificationEventType;
import ma.nobti.notification.domain.model.NotificationStatus;
import ma.nobti.notification.domain.port.NotificationChannelPort;
import ma.nobti.notification.domain.port.NotificationDeliveryException;
import ma.nobti.notification.domain.port.NotificationDeliveryRepository;
import ma.nobti.notification.domain.port.NotificationEventRepository;
import ma.nobti.notification.domain.port.NotificationRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Polls due deliveries, sends them through the channel adapters, records the outcome and schedules
 * retries with backoff. Cross-instance safe via ShedLock.
 */
@Service
@RequiredArgsConstructor
public class NotificationDispatchService {

    private static final int MAX_ATTEMPTS = 3;
    /** Shorter than the scheduler lock. */
    private static final Duration MAX_RUN = Duration.ofMinutes(1);
    /** Longer than any single send takes. */
    private static final Duration LEASE = Duration.ofMinutes(2);

    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final NotificationEventRepository events;
    private final List<NotificationChannelPort> channels;
    private final TransactionTemplate transaction;

    @Scheduled(fixedDelayString = "${notification.dispatch.poll-interval-ms:5000}")
    @SchedulerLock(name = "notification-dispatch", lockAtMostFor = "2m", lockAtLeastFor = "1s")
    public void dispatchDue() {
        Instant end = Instant.now().plus(MAX_RUN);
        while (Instant.now().isBefore(end)) {
            NotificationDelivery delivery = transaction.execute(status -> claimNext());
            if (delivery == null) {
                return;
            }
            dispatch(delivery);
        }
    }

    private NotificationDelivery claimNext() {
        return deliveries.lockNextDue(Instant.now()).map(delivery -> {
            delivery.markSending(Instant.now().plus(LEASE));
            return deliveries.saveDelivery(delivery);
        }).orElse(null);
    }

    /** Sends without a transaction, then saves the result at once: a crash can repeat this message only. */
    private void dispatch(NotificationDelivery delivery) {
        Notification notification = notifications.findById(delivery.getNotificationId()).orElse(null);
        if (notification == null) {
            delivery.markSuppressed("NOTIFICATION_MISSING", "notification not found");
            transaction.executeWithoutResult(status -> deliveries.saveDelivery(delivery));
            return;
        }
        NotificationChannelPort adapter = channels.stream()
                .filter(c -> c.channel() == delivery.getChannel())
                .findFirst()
                .orElse(null);
        NotificationDeliveryException failure = null;
        long startedAt = System.nanoTime();
        if (adapter != null) {
            try {
                adapter.send(notification, delivery);
            } catch (NotificationDeliveryException e) {
                failure = e;
            } catch (Exception e) {
                failure = new NotificationDeliveryException(false, true, e.getMessage(), e);
            }
        }
        int elapsedMs = elapsedMs(startedAt);
        NotificationDeliveryException result = failure;
        transaction.executeWithoutResult(status -> {
            if (adapter == null) {
                delivery.markFailed("NO_ADAPTER", "no adapter for channel " + delivery.getChannel(), null);
                events.record(NotificationEvent.of(delivery.getNotificationId(), delivery.getId(),
                        NotificationEventType.FAILED, Map.of("reason", "NO_ADAPTER")));
            } else if (result != null) {
                handleFailure(delivery, result);
            } else {
                delivery.markSent(null, elapsedMs);
                events.record(NotificationEvent.of(delivery.getNotificationId(), delivery.getId(),
                        NotificationEventType.SENT, Map.of("channel", delivery.getChannel().name())));
            }
            deliveries.saveDelivery(delivery);
            notifications.findById(notification.getId()).ifPresent(this::refreshStatus);
        });
    }

    private void handleFailure(NotificationDelivery delivery, NotificationDeliveryException e) {
        if (e.isInvalidRecipient()) {
            delivery.markSuppressed("INVALID_RECIPIENT", e.getMessage());
            events.record(NotificationEvent.of(delivery.getNotificationId(), delivery.getId(),
                    NotificationEventType.SUPPRESSED, Map.of("reason", "INVALID_RECIPIENT")));
            return;
        }
        boolean retry = e.isRetryable() && delivery.getAttempt() < MAX_ATTEMPTS;
        Instant nextAttemptAt = retry ? Instant.now().plus(backoff(delivery.getAttempt())) : null;
        delivery.markFailed(retry ? "DELIVERY_FAILED" : "PERMANENT_FAILURE", e.getMessage(), nextAttemptAt);
        events.record(NotificationEvent.of(delivery.getNotificationId(), delivery.getId(),
                NotificationEventType.FAILED, Map.of("retry", retry)));
    }

    private void refreshStatus(Notification notification) {
        List<NotificationDelivery> all = deliveries.findByNotificationId(notification.getId());
        boolean pending = all.stream().anyMatch(d -> !d.terminal());
        boolean success = all.stream().anyMatch(d -> d.getStatus() == ma.nobti.notification.domain.model.DeliveryStatus.SENT
                || d.getStatus() == ma.nobti.notification.domain.model.DeliveryStatus.DELIVERED);
        boolean failure = all.stream().anyMatch(d -> d.getStatus() == ma.nobti.notification.domain.model.DeliveryStatus.FAILED
                || d.getStatus() == ma.nobti.notification.domain.model.DeliveryStatus.SUPPRESSED);

        NotificationStatus status;
        if (pending) {
            status = NotificationStatus.QUEUED;
        } else if (failure && success) {
            status = NotificationStatus.PARTIAL;
        } else if (failure) {
            status = NotificationStatus.FAILED;
        } else {
            status = NotificationStatus.SENT;
        }
        if (notification.getStatus() != status) {
            notification.setStatus(status);
            notifications.saveNotification(notification);
        }
    }

    private static int elapsedMs(long startedAt) {
        return (int) ((System.nanoTime() - startedAt) / 1_000_000);
    }

    private static Duration backoff(int attempt) {
        return switch (attempt) {
            case 1 -> Duration.ofMinutes(1);
            case 2 -> Duration.ofMinutes(5);
            default -> Duration.ofMinutes(15);
        };
    }
}
