package ma.nobti.queue.application.service;

import ma.nobti.queue.domain.event.ClientJoinedQueueEvent;
import ma.nobti.queue.domain.event.ClientLeftQueueEvent;
import ma.nobti.queue.domain.event.ClientTurnStartedEvent;
import ma.nobti.queue.domain.event.QueueAdvancedEvent;
import ma.nobti.queue.domain.model.QueueStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.UUID;

@Service
public class QueueWebSocketService {

    private static final Logger log = LoggerFactory.getLogger(QueueWebSocketService.class);

    private final SimpMessagingTemplate messagingTemplate;

    public QueueWebSocketService(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    // Any signed-in user can follow a queue topic, so its messages never say who joined or left.
    // Everything is sent after the commit: a phone asks for the new state as soon as it hears of it.

    @TransactionalEventListener(fallbackExecution = true)
    public void onClientJoined(ClientJoinedQueueEvent event) {
        String topic = "/topic/queues/" + event.providerId();
        messagingTemplate.convertAndSend(topic, Map.of(
                "event", "client.joined",
                "providerId", event.providerId().toString()
        ));
        log.debug("WebSocket notification sent to {}", topic);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onClientLeft(ClientLeftQueueEvent event) {
        String topic = "/topic/queues/" + event.providerId();
        messagingTemplate.convertAndSend(topic, Map.of(
                "event", "client.left",
                "providerId", event.providerId().toString()
        ));
        log.debug("WebSocket notification sent to {}", topic);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onClientTurnStarted(ClientTurnStartedEvent event) {
        String clientTopic = "/queue/turns/" + event.clientId();
        messagingTemplate.convertAndSend(clientTopic, Map.of(
                "event", "turn.started",
                "providerId", event.providerId().toString(),
                "clientId", event.clientId().toString(),
                "queueId", event.queueId().toString()
        ));
        log.debug("WebSocket turn notification sent to {}", clientTopic);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onQueueAdvanced(QueueAdvancedEvent event) {
        String topic = "/topic/queues/" + event.providerId();
        messagingTemplate.convertAndSend(topic, Map.of(
                "event", "queue.advanced",
                "providerId", event.providerId().toString()
        ));
        log.debug("WebSocket notification sent to {}", topic);
    }

    /** Broadcasts a queue status change (pause/resume/close) so clients update immediately. */
    public void broadcastQueueStatus(UUID providerId, QueueStatus status) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            sendQueueStatus(providerId, status);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sendQueueStatus(providerId, status);
            }
        });
    }

    private void sendQueueStatus(UUID providerId, QueueStatus status) {
        String topic = "/topic/queues/" + providerId;
        messagingTemplate.convertAndSend(topic, Map.of(
                "event", "queue.status",
                "providerId", providerId.toString(),
                "status", status.name()
        ));
        log.debug("WebSocket queue status sent to {} ({})", topic, status);
    }
}
