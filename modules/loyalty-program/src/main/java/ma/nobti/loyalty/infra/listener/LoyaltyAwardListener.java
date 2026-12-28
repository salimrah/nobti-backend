package ma.nobti.loyalty.infra.listener;

import java.util.List;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import ma.nobti.loyalty.application.service.LoyaltyApplicationService;
import ma.nobti.loyalty.domain.port.service.ProviderLoyaltyPolicyPort;
import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Awards loyalty points when a queue service is completed. The per-provider rate comes from
 * {@link ProviderLoyaltyPolicyPort}; a rate of 0 disables awarding for that provider.
 */
@Component
public class LoyaltyAwardListener implements EventTaskHandler<ClientServiceCompletedEvent> {

    private static final Logger log = LoggerFactory.getLogger(LoyaltyAwardListener.class);

    private final LoyaltyApplicationService loyaltyService;
    private final ProviderLoyaltyPolicyPort loyaltyPolicy;

    public LoyaltyAwardListener(LoyaltyApplicationService loyaltyService,
                                ProviderLoyaltyPolicyPort loyaltyPolicy) {
        this.loyaltyService = loyaltyService;
        this.loyaltyPolicy = loyaltyPolicy;
    }

    @Override
    public String name() {
        return "loyalty-points";
    }

    @Override
    public List<Class<? extends ClientServiceCompletedEvent>> types() {
        return List.of(ClientServiceCompletedEvent.class);
    }

    @Override
    public void handle(ClientServiceCompletedEvent event) {
        int points = loyaltyPolicy.pointsPerVisit(event.providerId());
        if (points <= 0) {
            log.info("Loyalty awarding disabled for provider {}; skipping", event.providerId());
            return;
        }
        log.info("Awarding {} loyalty points to client {} at provider {}",
                points, event.clientId(), event.providerId());
        loyaltyService.awardPoints(event.clientId(), event.providerId(), points,
                "SERVICE_COMPLETED", event.queueId());
    }
}
