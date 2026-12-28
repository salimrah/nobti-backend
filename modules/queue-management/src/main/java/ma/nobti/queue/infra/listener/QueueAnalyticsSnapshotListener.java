package ma.nobti.queue.infra.listener;

import java.util.List;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import ma.nobti.queue.application.service.QueueAnalyticsService;
import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import org.springframework.stereotype.Component;

/** Keeps the totals of the day up to date after each visit. */
@Component
public class QueueAnalyticsSnapshotListener implements EventTaskHandler<ClientServiceCompletedEvent> {

    private final QueueAnalyticsService analyticsService;

    public QueueAnalyticsSnapshotListener(QueueAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @Override
    public String name() {
        return "queue-analytics";
    }

    @Override
    public List<Class<? extends ClientServiceCompletedEvent>> types() {
        return List.of(ClientServiceCompletedEvent.class);
    }

    @Override
    public void handle(ClientServiceCompletedEvent event) {
        analyticsService.saveTodaySnapshot(event.providerId());
    }
}
