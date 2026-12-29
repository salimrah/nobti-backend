package ma.nobti.app.events;

import ma.nobti.booking.domain.event.AppointmentChangedEvent;
import ma.nobti.identity.infrastructure.email.EmailTaskHandler;
import ma.nobti.provider.domain.event.ProviderCreatedEvent;
import ma.nobti.provider.domain.event.ProviderRatedEvent;
import ma.nobti.provider.domain.event.ProviderStatusChangedEvent;
import ma.nobti.provider.domain.event.ProviderUpdatedEvent;
import ma.nobti.provider.domain.model.ProviderStatus;
import ma.nobti.queue.domain.event.ClientJoinedQueueEvent;
import ma.nobti.queue.domain.event.ClientLeftQueueEvent;
import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import ma.nobti.queue.domain.event.ClientTurnStartedEvent;
import ma.nobti.queue.domain.event.QueueAdvancedEvent;
import ma.nobti.shared.infra.event.task.EventTasks;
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
                new QueueAdvancedEvent(ID, ID),
                new AppointmentChangedEvent(AppointmentChangedEvent.Change.BOOKED, new AppointmentChangedEvent.Details(
                        ID, ID, null, ID, ID, "Name", "Cut", Instant.now(), "Africa/Casablanca")),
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
