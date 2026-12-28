package ma.nobti.loyalty;

import ma.nobti.loyalty.domain.port.LoyaltyPointsRepository;
import ma.nobti.loyalty.domain.port.service.ProviderLoyaltyPolicyPort;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import ma.nobti.shared.AbstractIntegrationTest;
import ma.nobti.shared.domain.event.EventBus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Points are awarded in the transaction that removes the task, so a visit counts exactly once. */
class LoyaltyAwardIntegrationTest extends AbstractIntegrationTest {

    @Autowired EventBus eventBus;
    @Autowired LoyaltyPointsRepository points;
    @Autowired ProviderLoyaltyPolicyPort policy;
    @Autowired ProviderRepository providers;

    @Test
    @DisplayName("A completed visit gives its points exactly once")
    void completedVisitGivesPoints() {
        UUID userId = existingUserId();
        UUID providerId = providers.save(Provider.create(existingUserId(), "Loyalty shop", "Haircut")).getId();
        int perVisit = policy.pointsPerVisit(providerId);
        assertThat(perVisit).isPositive();

        eventBus.publish(new ClientServiceCompletedEvent(providerId, userId, UUID.randomUUID(), null));

        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject(
                "select count(*) from event_task where handler = 'loyalty-points' and payload like ?", Long.class, "%" + userId + "%") == 0);
        assertThat(points.findByUserIdAndProviderId(userId, providerId))
                .hasValueSatisfying(p -> assertThat(p.getTotalPoints()).isEqualTo(perVisit));
    }
}
