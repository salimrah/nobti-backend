package ma.nobti.queue;

import ma.nobti.shared.domain.port.ProviderLookupPort;
import ma.nobti.queue.application.service.QueueWaitlistApplicationService;
import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueWaitlistEntry;
import ma.nobti.queue.domain.model.QueueWaitlistStatus;
import ma.nobti.queue.domain.port.ClientDisplayNamePort;
import ma.nobti.queue.domain.port.QueueNotificationPort;
import ma.nobti.queue.domain.port.QueueRepository;
import ma.nobti.queue.domain.port.QueueWaitlistRepository;
import ma.nobti.shared.domain.exception.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueueWaitlistApplicationServiceTest {

    @Mock QueueWaitlistRepository waitlistRepository;
    @Mock QueueRepository queueRepository;
    @Mock QueueNotificationPort notificationPort;
    @Mock ProviderLookupPort providerLookupPort;
    @Mock ma.nobti.shared.domain.activity.ActivityLog activity;
    @Mock ClientDisplayNamePort clientDisplayNamePort;

    private QueueWaitlistApplicationService service;

    private final UUID providerId = UUID.randomUUID();
    private final UUID clientId = UUID.randomUUID();

    @Mock ma.nobti.queue.domain.port.BusinessHoursPort businessHours;
    @Mock ma.nobti.queue.domain.port.ProviderQueuePolicyPort queuePolicy;

    @BeforeEach
    void setUp() {
        service = new QueueWaitlistApplicationService(
                waitlistRepository, queueRepository, notificationPort, providerLookupPort, clientDisplayNamePort,
                businessHours, queuePolicy, activity);
    }

    private QueueWaitlistEntry savedEntry(UUID forClient) {
        QueueWaitlistEntry entry = new QueueWaitlistEntry(providerId, forClient);
        ReflectionTestUtils.setField(entry, "id", UUID.randomUUID());
        return entry;
    }

    @Test
    @DisplayName("Joining the waitlist persists a WAITING entry")
    void joinCreatesEntry() {
        when(queueRepository.findByProviderId(providerId)).thenReturn(Optional.empty());
        when(waitlistRepository.findActiveByProviderAndClient(providerId, clientId)).thenReturn(Optional.empty());
        when(waitlistRepository.save(any())).thenAnswer(inv -> {
            QueueWaitlistEntry e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", UUID.randomUUID());
            return e;
        });

        var response = service.joinWaitlist(providerId, clientId);

        assertThat(response.status()).isEqualTo("WAITING");
        assertThat(response.providerId()).isEqualTo(providerId.toString());
        verify(waitlistRepository).save(any());
    }

    @Test
    @DisplayName("Joining twice is rejected")
    void joinTwiceRejected() {
        when(queueRepository.findByProviderId(providerId)).thenReturn(Optional.empty());
        when(waitlistRepository.findActiveByProviderAndClient(providerId, clientId))
                .thenReturn(Optional.of(savedEntry(clientId)));

        assertThatThrownBy(() -> service.joinWaitlist(providerId, clientId))
                .isInstanceOf(ValidationException.class);
        verify(waitlistRepository, never()).save(any());
    }

    @Test
    @DisplayName("Leaving the waitlist cancels the entry")
    void leaveCancels() {
        QueueWaitlistEntry entry = savedEntry(clientId);
        when(waitlistRepository.findActiveByProviderAndClient(providerId, clientId)).thenReturn(Optional.of(entry));

        service.leaveWaitlist(providerId, clientId);

        assertThat(entry.getStatus()).isEqualTo(QueueWaitlistStatus.CANCELLED);
        verify(waitlistRepository).save(entry);
    }

    @Test
    @DisplayName("Notifying marks the oldest WAITING entries NOTIFIED and pushes to each")
    void notifyMarksAndPushes() {
        QueueWaitlistEntry first = savedEntry(UUID.randomUUID());
        QueueWaitlistEntry second = savedEntry(UUID.randomUUID());
        when(waitlistRepository.findActiveByProvider(providerId)).thenReturn(List.of(first, second));
        when(waitlistRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        int notified = service.notifyWaitlist(providerId, 1);

        assertThat(notified).isEqualTo(1);
        assertThat(first.getStatus()).isEqualTo(QueueWaitlistStatus.NOTIFIED);
        assertThat(first.getNotifiedAt()).isNotNull();
        assertThat(second.getStatus()).isEqualTo(QueueWaitlistStatus.WAITING);
        verify(notificationPort).notifyWaitlistOpen(eq(first.getClientId()), eq(providerId), any());
        verify(notificationPort, never()).notifyWaitlistOpen(eq(second.getClientId()), eq(providerId), any());
    }

    @Test
    @DisplayName("People hear it only while they can really join")
    void notifyOnlyWhenOpen() {
        var policy = new ma.nobti.queue.domain.port.ProviderQueuePolicyPort.QueuePolicy(10, true, false);
        var noWalkIns = new ma.nobti.queue.domain.port.ProviderQueuePolicyPort.QueuePolicy(10, false, false);
        Queue paused = new Queue(providerId);
        paused.pause();
        when(queueRepository.findByProviderId(providerId)).thenReturn(Optional.of(paused), Optional.empty());
        when(businessHours.isOpenNow(providerId)).thenReturn(false, true);
        when(queuePolicy.policy(providerId)).thenReturn(noWalkIns, policy);
        when(waitlistRepository.findActiveByProvider(providerId)).thenReturn(List.of(savedEntry(clientId)));

        assertThat(service.notifyIfOpen(providerId)).as("paused").isZero();
        assertThat(service.notifyIfOpen(providerId)).as("before the hours").isZero();
        assertThat(service.notifyIfOpen(providerId)).as("no walk-ins").isZero();
        assertThat(service.notifyIfOpen(providerId)).isOne();
        verify(notificationPort).notifyWaitlistOpen(eq(clientId), eq(providerId), any());
    }

    @Test
    @DisplayName("Converting an active entry marks it CONVERTED")
    void markConverted() {
        QueueWaitlistEntry entry = savedEntry(clientId);
        when(waitlistRepository.findActiveByProviderAndClient(providerId, clientId)).thenReturn(Optional.of(entry));

        service.markConverted(providerId, clientId);

        assertThat(entry.getStatus()).isEqualTo(QueueWaitlistStatus.CONVERTED);
    }

    @Test
    @DisplayName("Provider waitlist is returned FIFO with client names and positions")
    void providerWaitlist() {
        QueueWaitlistEntry first = savedEntry(UUID.randomUUID());
        QueueWaitlistEntry second = savedEntry(UUID.randomUUID());
        when(waitlistRepository.findActiveByProvider(providerId)).thenReturn(List.of(first, second));
        when(clientDisplayNamePort.findDisplayNames(any(Set.class)))
                .thenReturn(Map.of(first.getClientId(), "Amine"));
        when(providerLookupPort.findProviderName(providerId)).thenReturn(Optional.of("Barber Atlas"));

        var list = service.getProviderWaitlist(providerId);

        assertThat(list).hasSize(2);
        assertThat(list.get(0).position()).isEqualTo(1);
        assertThat(list.get(0).clientName()).isEqualTo("Amine");
        assertThat(list.get(0).providerName()).isEqualTo("Barber Atlas");
        assertThat(list.get(1).position()).isEqualTo(2);
    }
}
