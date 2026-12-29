package ma.nobti.queue.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import ma.nobti.shared.domain.event.BaseDomainEvent;

import java.util.UUID;

/** The places in the line changed although nobody joined or left: a visit started or ended, or someone goes first. */
public class QueueAdvancedEvent extends BaseDomainEvent {

    private final UUID providerId;
    private final UUID queueId;

    @JsonCreator
    public QueueAdvancedEvent(
            @JsonProperty("providerId") UUID providerId,
            @JsonProperty("queueId") UUID queueId) {
        this.providerId = providerId;
        this.queueId = queueId;
    }

    public UUID providerId() { return providerId; }
    public UUID queueId() { return queueId; }

    @Override
    public String eventType() { return "queue.advanced"; }
}
