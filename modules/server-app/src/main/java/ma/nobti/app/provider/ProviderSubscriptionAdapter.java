package ma.nobti.app.provider;

import lombok.RequiredArgsConstructor;
import ma.nobti.provider.domain.port.ProviderSubscriptionPort;
import ma.nobti.subscription.domain.model.ProviderSubscription;
import ma.nobti.subscription.domain.model.SubscriptionTier;
import ma.nobti.subscription.domain.port.ProviderSubscriptionRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Composition-root adapter implementing the provider module's subscription contract with the
 * subscription module's entities. Neither module sees the other's internals.
 */
@Component
@RequiredArgsConstructor
public class ProviderSubscriptionAdapter implements ProviderSubscriptionPort {

    private final ProviderSubscriptionRepository subscriptions;

    @Override
    public void createFree(UUID providerId) {
        subscriptions.save(new ProviderSubscription(providerId, SubscriptionTier.FREE));
    }

    @Override
    public int maxServices(UUID providerId) {
        return subscriptions.findByProviderId(providerId)
                .map(ProviderSubscription::getMaxServices)
                .orElse(SubscriptionTier.FREE.maxServices());
    }

    @Override
    public Map<UUID, String> tiers(Collection<UUID> providerIds) {
        Map<UUID, String> tiers = new HashMap<>();
        providerIds.forEach(id -> tiers.put(id, SubscriptionTier.FREE.name()));
        subscriptions.findByProviderIdIn(providerIds)
                .forEach(subscription -> tiers.put(subscription.getProviderId(), subscription.getTier().name()));
        return tiers;
    }
}
