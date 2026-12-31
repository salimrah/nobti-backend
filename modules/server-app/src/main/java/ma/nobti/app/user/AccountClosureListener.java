package ma.nobti.app.user;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.application.service.BookingApplicationService;
import ma.nobti.shared.domain.port.ProviderLookupPort;
import ma.nobti.provider.application.service.ProviderApprovalService;
import ma.nobti.queue.application.service.QueueApplicationService;
import ma.nobti.queue.application.service.QueueQueryService;
import ma.nobti.queue.domain.model.LeaveReason;
import ma.nobti.shared.domain.event.AccountDeletionRequested;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Withdraws a deleted user from everything that is still running: queues, bookings, messages and, for a
 * provider, the business itself. Runs in the transaction of the request.
 */
@Component
@RequiredArgsConstructor
public class AccountClosureListener {

    private final QueueApplicationService queueApplicationService;
    private final QueueQueryService queueQueryService;
    private final BookingApplicationService bookings;
    private final ProviderApprovalService providerApprovalService;
    private final ProviderLookupPort providerLookup;
    private final JdbcTemplate jdbc;

    @EventListener
    @Transactional
    public void onAccountDeletionRequested(AccountDeletionRequested event) {
        UUID userId = event.getUserId();
        queueQueryService.findOpenQueuesOf(userId).forEach(providerId -> queueApplicationService.leaveQueue(
                providerId, userId, LeaveReason.ACCOUNT_DELETED));
        bookings.cancelUpcomingOfClient(userId);

        providerLookup.findProviderIdByUserId(userId).ifPresent(providerId -> {
            queueApplicationService.closeQueueIfPresent(providerId);
            bookings.cancelUpcomingOfProvider(providerId);
            providerApprovalService.suspendProvider(providerId);
        });

        // Stop messages to the person's phone.
        jdbc.update("DELETE FROM devices WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM service_reminder WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM queue_waitlist WHERE client_id = ?", userId);
    }
}
