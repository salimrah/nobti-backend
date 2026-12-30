package ma.nobti.activity;

import ma.nobti.activity.application.AppActivityRequest;
import ma.nobti.activity.application.AppActivityRequest.Sent;
import ma.nobti.activity.application.AppActivityService;
import ma.nobti.activity.domain.AppActivityPort;
import ma.nobti.activity.domain.AppEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AppActivityServiceTest {

    private static final Instant NOW = Instant.parse("2027-01-15T10:00:00Z");

    private final AppActivityPort store = mock(AppActivityPort.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final AppActivityService service = new AppActivityService(store, clock, true);
    private final UUID user = UUID.randomUUID();

    private static Sent sent(String name, Instant at, Map<String, Object> props) {
        return new Sent(UUID.randomUUID(), name, at, null, null, props);
    }

    private List<AppEvent> saved(Instant sentAt, Sent... events) {
        when(store.permission(user)).thenReturn(Optional.of(true));
        service.save(user, new AppActivityRequest(sentAt, List.of(events)));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AppEvent>> saved = ArgumentCaptor.forClass(List.class);
        verify(store).save(any(), saved.capture());
        return saved.getValue();
    }

    @Test
    void withoutPermissionNothingIsStored() {
        when(store.permission(user)).thenReturn(Optional.empty(), Optional.of(false));
        AppActivityRequest request = new AppActivityRequest(NOW, List.of(sent("session.started", NOW, null)));

        service.save(user, request);
        service.save(user, request);

        verify(store, never()).save(any(), any());
    }

    @Test
    void whileRecordingIsOffNobodyIsAsked() {
        AppActivityService off = new AppActivityService(store, clock, false);

        assertThat(off.change(user, true, "1").available()).isFalse();
        verify(store, never()).savePermission(any(), org.mockito.ArgumentMatchers.anyBoolean(), any());
        // Saying no always works.
        off.change(user, false, "1");
        verify(store).savePermission(user, false, "1");
    }

    @Test
    void aWrongClockIsCorrected() {
        Instant phone = NOW.plus(Duration.ofHours(3));

        assertThat(saved(phone, sent("session.started", phone.minusSeconds(60), Map.of())))
                .singleElement().satisfies(event -> assertThat(event.occurredAt()).isEqualTo(NOW.minusSeconds(60)));
    }

    @Test
    void theFutureBecomesNowAndLongAgoIsLeftOut() {
        List<AppEvent> events = saved(NOW, sent("session.started", NOW.plusSeconds(500), null),
                sent("session.started", NOW.minus(Duration.ofDays(8)), null));

        assertThat(events).singleElement().satisfies(event -> assertThat(event.occurredAt()).isEqualTo(NOW));
    }

    @Test
    void textsUnknownFieldsAndEventsOfTheBackendAreRefused() {
        List<AppEvent> events = saved(NOW,
                sent("search.done", NOW, Map.of("results", 3, "area", "33.60,-7.60")),
                sent("search.done", NOW, Map.of("category", "a barber near my house")),
                sent("search.done", NOW, Map.of("words", "barber")),
                sent("queue.completed", NOW, Map.of()),
                sent("nonsense", NOW, Map.of()));

        assertThat(events).hasSize(1);
        verify(store, org.mockito.Mockito.times(2)).countRefused("search.done", 1);
        verify(store, org.mockito.Mockito.times(2)).countRefused("unknown", 1);
    }
}
