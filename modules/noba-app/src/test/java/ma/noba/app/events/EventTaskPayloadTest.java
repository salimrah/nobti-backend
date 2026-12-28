package ma.noba.app.events;

import ma.noba.identity.infrastructure.email.EmailTaskHandler;
import ma.noba.provider.domain.event.ProviderCreatedEvent;
import ma.noba.provider.domain.event.ProviderRatedEvent;
import ma.noba.provider.domain.event.ProviderStatusChangedEvent;
import ma.noba.provider.domain.event.ProviderUpdatedEvent;
import ma.noba.provider.domain.model.ProviderStatus;
import ma.noba.queue.domain.event.ClientJoinedQueueEvent;
import ma.noba.queue.domain.event.ClientLeftQueueEvent;
import ma.noba.queue.domain.event.ClientServiceCompletedEvent;
import ma.noba.queue.domain.event.ClientTurnStartedEvent;
import ma.noba.shared.infra.event.task.EventTasks;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class EventTaskPayloadTest {

    private static final UUID ID = UUID.randomUUID();

    static Stream<Object> payloads() {
        return Stream.of(
                new ClientJoinedQueueEvent(ID, ID, ID, 3, Instant.now()),
                new ClientTurnStartedEvent(ID, ID, ID),
                new ClientLeftQueueEvent(ID, ID, ID),
                new ClientServiceCompletedEvent(ID, ID, ID, "service"),
                new ProviderCreatedEvent(ID, ID),
                new ProviderUpdatedEvent(ID),
                new ProviderStatusChangedEvent(ID, ID, ProviderStatus.PENDING, ProviderStatus.ACTIVE),
                new ProviderRatedEvent(ID, ID, 5),
                new EmailTaskHandler.Email("a@example.com", "Subject", "Body"));
    }

    /** Includes the event id, which keeps a repeated task from notifying twice. */
    @ParameterizedTest
    @MethodSource("payloads")
    void survivesStorage(Object payload) {
        assertThat(EventTasks.fromJson(EventTasks.toJson(payload), payload.getClass()))
                .usingRecursiveComparison().isEqualTo(payload);
    }
}
