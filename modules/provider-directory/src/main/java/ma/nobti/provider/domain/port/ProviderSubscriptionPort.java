package ma.nobti.provider.domain.port;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Provider-owned view of subscriptions. Keeps the provider module free of the subscription
 * module's entities and of its persistence port, so subscription billing can later be replaced
 * or moved to a service without touching provider code.
 */
public interface ProviderSubscriptionPort {

    /** Creates the default free subscription for a newly created provider. */
    void createFree(UUID providerId);

    /** Maximum number of services allowed by the provider's current plan. */
    int maxServices(UUID providerId);

    /** Tier name of each provider, for example {@code FREE}. Providers without a subscription are FREE. */
    Map<UUID, String> tiers(Collection<UUID> providerIds);
}
