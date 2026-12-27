package ma.noba.queue.infra.listener;

import ma.noba.queue.application.service.QueueAnalyticsService;
import ma.noba.queue.domain.event.ClientServiceCompletedEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Keeps the totals of the day up to date after each visit. */
@Component
public class QueueAnalyticsSnapshotListener {

    private final QueueAnalyticsService analyticsService;

    public QueueAnalyticsSnapshotListener(QueueAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onServiceCompleted(ClientServiceCompletedEvent event) {
        analyticsService.saveTodaySnapshot(event.providerId());
    }
}
