package ma.nobti.queue.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import ma.nobti.queue.application.dto.WaitlistEntryResponse;
import ma.nobti.queue.domain.model.Queue;
import ma.nobti.queue.domain.model.QueueStatus;
import ma.nobti.queue.domain.model.QueueWaitlistEntry;
import ma.nobti.queue.domain.model.QueueWaitlistStatus;
import ma.nobti.queue.domain.port.service.BusinessHoursPort;
import ma.nobti.queue.domain.port.service.ClientDisplayNamePort;
import ma.nobti.queue.domain.port.service.ProviderQueuePolicyPort;
import ma.nobti.queue.domain.port.service.QueueNotificationPort;
import ma.nobti.queue.domain.port.service.QueueRepository;
import ma.nobti.queue.domain.port.service.QueueWaitlistRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Manages the persistent waitlist: clients register interest when they cannot join a queue
 * (closed/paused) and are notified when the provider opens it.
 */
@Service
@RequiredArgsConstructor
public class QueueWaitlistApplicationService {

    private static final Logger log = LoggerFactory.getLogger(QueueWaitlistApplicationService.class);

    private final QueueWaitlistRepository waitlistRepository;
    private final QueueRepository queueRepository;
    private final QueueNotificationPort notificationPort;
    private final ProviderLookupPort providerLookupPort;
    private final ClientDisplayNamePort clientDisplayNamePort;
    private final BusinessHoursPort businessHours;
    private final ProviderQueuePolicyPort queuePolicy;
    private final ActivityLog activity;

    @Transactional
    public WaitlistEntryResponse joinWaitlist(UUID providerId, UUID clientId) {
        Queue queue = queueRepository.findByProviderId(providerId).orElse(null);
        if (queue != null && queue.getActiveMembers().stream().anyMatch(m -> m.getClientId().equals(clientId))) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "You are already in the queue");
        }
        if (waitlistRepository.findActiveByProviderAndClient(providerId, clientId).isPresent()) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "You are already on the waitlist");
        }
        QueueWaitlistEntry entry = waitlistRepository.save(new QueueWaitlistEntry(providerId, clientId));
        activity.record(ActivityEvent.of(ActivityName.WAITLIST_JOINED, providerId, clientId, null));
        return toResponse(entry, providerName(providerId), null, 0);
    }

    @Transactional
    public void leaveWaitlist(UUID providerId, UUID clientId) {
        QueueWaitlistEntry entry = waitlistRepository.findActiveByProviderAndClient(providerId, clientId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUEUE_NOT_FOUND, "No active waitlist entry"));
        entry.cancel();
        waitlistRepository.save(entry);
        activity.record(of(ActivityName.WAITLIST_LEFT, entry).with("wasTold", entry.getNotifiedAt() != null));
    }

    private static ActivityEvent of(ActivityName name, QueueWaitlistEntry entry) {
        return ActivityEvent.of(name, entry.getProviderId(), entry.getClientId(), null)
                .with("minutes", QueueActivity.minutes(entry.getCreatedAt(), Instant.now()));
    }

    /**
     * Marks any active waitlist entry as converted (called when the client joins the queue).
     *
     * @return whether the client was on the waitlist
     */
    @Transactional
    public boolean markConverted(UUID providerId, UUID clientId) {
        return waitlistRepository.findActiveByProviderAndClient(providerId, clientId).map(entry -> {
            entry.convert();
            waitlistRepository.save(entry);
            activity.record(of(ActivityName.WAITLIST_CONVERTED, entry).with("wasTold", entry.getNotifiedAt() != null));
            return true;
        }).orElse(false);
    }

    @Transactional(readOnly = true)
    public List<WaitlistEntryResponse> getMyWaitlist(UUID clientId) {
        return waitlistRepository.findActiveByClient(clientId).stream()
                .map(e -> toResponse(e, providerName(e.getProviderId()), null, 0))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<WaitlistEntryResponse> getProviderWaitlist(UUID providerId) {
        List<QueueWaitlistEntry> entries = waitlistRepository.findActiveByProvider(providerId);
        Set<UUID> ids = entries.stream().map(QueueWaitlistEntry::getClientId).collect(Collectors.toSet());
        Map<UUID, String> names = ids.isEmpty() ? Map.of() : clientDisplayNamePort.findDisplayNames(ids);
        String providerName = providerName(providerId);
        return IntStream.range(0, entries.size())
                .mapToObj(i -> toResponse(entries.get(i), providerName, names.get(entries.get(i).getClientId()), i + 1))
                .toList();
    }

    /** Tells the waitlist if people can join right now, by the opening hours and the queue. */
    @Transactional
    // Whoever opens the page now must not read that it is closed.
    @CacheEvict(value = "providerDetails", key = "#providerId", condition = "#result > 0")
    public int notifyIfOpen(UUID providerId) {
        boolean takesPeople = queueRepository.findByProviderId(providerId)
                .map(queue -> queue.getStatus() == QueueStatus.ACTIVE).orElse(true);
        return takesPeople && businessHours.isOpenNow(providerId) && queuePolicy.policy(providerId).walkInsEnabled()
                ? notifyWaitlist(providerId, 20) : 0;
    }

    /**
     * Notifies up to {@code limit} oldest waiting clients that the queue is open / has room.
     * A failed push never aborts the others.
     */
    @Transactional
    public int notifyWaitlist(UUID providerId, int limit) {
        if (limit <= 0) {
            return 0;
        }
        List<QueueWaitlistEntry> waiting = waitlistRepository.findActiveByProvider(providerId).stream()
                .filter(e -> e.getStatus() == QueueWaitlistStatus.WAITING)
                .limit(limit)
                .toList();
        for (QueueWaitlistEntry entry : waiting) {
            entry.markNotified();
            waitlistRepository.save(entry);
            activity.record(of(ActivityName.WAITLIST_TOLD, entry));
            try {
                notificationPort.notifyWaitlistOpen(entry.getClientId(), providerId, String.valueOf(entry.getId()));
            } catch (Exception e) {
                log.warn("Waitlist notification failed for client {} at provider {}: {}",
                        entry.getClientId(), providerId, e.getMessage());
            }
        }
        return waiting.size();
    }

    private String providerName(UUID providerId) {
        return providerLookupPort.findProviderName(providerId).orElse(null);
    }

    private WaitlistEntryResponse toResponse(QueueWaitlistEntry entry, String providerName, String clientName, int position) {
        return new WaitlistEntryResponse(
                entry.getId().toString(),
                entry.getProviderId().toString(),
                providerName,
                entry.getClientId().toString(),
                clientName,
                entry.getStatus().name(),
                position,
                entry.getCreatedAt(),
                entry.getNotifiedAt());
    }
}
