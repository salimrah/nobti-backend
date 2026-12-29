package ma.nobti.app.events;

import com.fasterxml.jackson.databind.ObjectMapper;
import ma.nobti.booking.domain.event.AppointmentCancelledByProviderEvent;
import ma.nobti.identity.domain.event.OtpFailedEvent;
import ma.nobti.identity.domain.event.OtpInitiatedEvent;
import ma.nobti.identity.domain.event.OtpVerifiedEvent;
import ma.nobti.identity.domain.event.UserAuthenticatedEvent;
import ma.nobti.provider.domain.event.ProviderCreatedEvent;
import ma.nobti.provider.domain.event.ProviderRatedEvent;
import ma.nobti.provider.domain.event.ProviderStatusChangedEvent;
import ma.nobti.provider.domain.event.ProviderUpdatedEvent;
import ma.nobti.qa.domain.event.QuestionAskedEvent;
import ma.nobti.queue.domain.event.ClientJoinedQueueEvent;
import ma.nobti.queue.domain.event.ClientLeftQueueEvent;
import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import ma.nobti.queue.domain.event.ClientTurnStartedEvent;
import ma.nobti.queue.domain.event.QueueAdvancedEvent;
import ma.nobti.shared.domain.event.AccountDeletionRequested;
import ma.nobti.shared.domain.event.DomainEvent;
import ma.nobti.shared.domain.event.UserOnboardingCompletedEvent;
import ma.nobti.shared.domain.event.UserSignedUpEvent;
import ma.nobti.shared.domain.event.UserStatusChangedEvent;
import ma.nobti.shared.domain.model.OutboxEvent;

import java.util.Map;
import java.util.function.Function;

public class EventDeserializer {

    private final ObjectMapper objectMapper;
    private final Map<String, Function<String, DomainEvent>> deserializers;

    public EventDeserializer() {
        this.objectMapper = new ObjectMapper();
        this.deserializers = Map.ofEntries(
                Map.entry("user.signed_up", json -> deserialize(json, UserSignedUpEvent.class)),
                Map.entry("user.authenticated", json -> deserialize(json, UserAuthenticatedEvent.class)),
                Map.entry("user.onboarding_completed", json -> deserialize(json, UserOnboardingCompletedEvent.class)),
                Map.entry("user.status_changed", json -> deserialize(json, UserStatusChangedEvent.class)),
                Map.entry("account.deletion_requested", json -> deserialize(json, AccountDeletionRequested.class)),
                Map.entry("otp.initiated", json -> deserialize(json, OtpInitiatedEvent.class)),
                Map.entry("otp.verified", json -> deserialize(json, OtpVerifiedEvent.class)),
                Map.entry("otp.failed", json -> deserialize(json, OtpFailedEvent.class)),
                Map.entry("queue.client.joined", json -> deserialize(json, ClientJoinedQueueEvent.class)),
                Map.entry("queue.client.left", json -> deserialize(json, ClientLeftQueueEvent.class)),
                Map.entry("queue.client.turn.started", json -> deserialize(json, ClientTurnStartedEvent.class)),
                Map.entry("queue.client.service.completed", json -> deserialize(json, ClientServiceCompletedEvent.class)),
                Map.entry("queue.advanced", json -> deserialize(json, QueueAdvancedEvent.class)),
                Map.entry("appointment.cancelled_by_provider", json -> deserialize(json, AppointmentCancelledByProviderEvent.class)),
                Map.entry("provider.created", json -> deserialize(json, ProviderCreatedEvent.class)),
                Map.entry("provider.updated", json -> deserialize(json, ProviderUpdatedEvent.class)),
                Map.entry("provider.rated", json -> deserialize(json, ProviderRatedEvent.class)),
                Map.entry("provider.status_changed", json -> deserialize(json, ProviderStatusChangedEvent.class)),
                Map.entry("qa.question.asked", json -> deserialize(json, QuestionAskedEvent.class))
        );
    }

    public DomainEvent deserialize(OutboxEvent outboxEvent) {
        Function<String, DomainEvent> deserializer = deserializers.get(outboxEvent.getEventType());
        if (deserializer == null) {
            throw new IllegalArgumentException("Unknown event type: " + outboxEvent.getEventType());
        }
        return deserializer.apply(outboxEvent.getPayload());
    }

    private <T extends DomainEvent> T deserialize(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            throw new RuntimeException("Failed to deserialize event: " + json, e);
        }
    }
}
