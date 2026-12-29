package ma.nobti.queue.infra.listener;

import ma.nobti.shared.domain.event.DomainEvent;
import java.util.List;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import ma.nobti.queue.application.service.WaitEstimateCalculator;
import ma.nobti.queue.domain.event.ClientJoinedQueueEvent;
import ma.nobti.queue.domain.event.ClientLeftQueueEvent;
import ma.nobti.queue.domain.event.ClientTurnStartedEvent;
import ma.nobti.queue.domain.port.service.QueueNotificationPort;
import ma.nobti.queue.infra.QueueScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Tells clients about their place in the queue. */
@Component
public class QueueEventListener implements EventTaskHandler<DomainEvent> {

    private static final Logger log = LoggerFactory.getLogger(QueueEventListener.class);

    private final QueueNotificationPort notificationPort;
    private final QueueScheduler queueScheduler;

    @Value("${queue.notification.reminder-before-minutes:5}")
    private int reminderBeforeMinutes;

    public QueueEventListener(QueueNotificationPort notificationPort, QueueScheduler queueScheduler) {
        this.notificationPort = notificationPort;
        this.queueScheduler = queueScheduler;
    }

    @Override
    public String name() {
        return "queue-notifications";
    }

    @Override
    public List<Class<? extends DomainEvent>> types() {
        return List.of(ClientJoinedQueueEvent.class, ClientTurnStartedEvent.class, ClientLeftQueueEvent.class);
    }

    @Override
    public void handle(DomainEvent event) {
        switch (event) {
            case ClientJoinedQueueEvent joined -> onClientJoined(joined);
            case ClientTurnStartedEvent started -> onTurnStarted(started);
            case ClientLeftQueueEvent left -> onClientLeft(left);
            default -> throw new IllegalArgumentException("Unexpected event: " + event.eventType());
        }
    }

    private void onClientJoined(ClientJoinedQueueEvent event) {
        log.info("Client {} joined queue for provider {} at position {}, estimated start: {}",
                event.clientId(), event.providerId(), event.position(), event.estimatedStartTime());

        notificationPort.notifyEstimatedWait(event.clientId(), event.providerId(),
                WaitEstimateCalculator.minutesUntil(event.estimatedStartTime()), event.eventId().toString());

        Instant reminderTime = event.estimatedStartTime().minus(reminderBeforeMinutes, ChronoUnit.MINUTES);

        if (reminderTime.isAfter(Instant.now())) {
            queueScheduler.scheduleTurnReminder(event.clientId(), event.providerId(), event.estimatedStartTime(), reminderTime);
            log.info("Scheduled turn reminder for client {} at {} ({} min before turn)",
                    event.clientId(), reminderTime, reminderBeforeMinutes);
        } else {
            log.info("Skipping reminder for client {} — estimated start is too soon ({} min away)",
                    event.clientId(), Duration.between(Instant.now(), event.estimatedStartTime()).toMinutes());
        }
    }

    private void onClientLeft(ClientLeftQueueEvent event) {
        log.info("Client {} left queue for provider {}",
                event.clientId(), event.providerId());
        queueScheduler.cancelTurnReminder(event.clientId());
    }

    private void onTurnStarted(ClientTurnStartedEvent event) {
        log.info("Turn started for client {} at provider {}",
                event.clientId(), event.providerId());
        notificationPort.notifyTurnStart(event.clientId(), event.providerId(), 0, event.eventId().toString());
        queueScheduler.cancelTurnReminder(event.clientId());
    }
}
