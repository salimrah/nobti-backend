package ma.nobti.payment.domain.port;

import ma.nobti.payment.domain.model.ProviderPayoutSettings;

import java.util.Optional;
import java.util.UUID;

public interface ProviderPayoutSettingsRepository {
    ProviderPayoutSettings save(ProviderPayoutSettings settings);
    Optional<ProviderPayoutSettings> findByProviderId(UUID providerId);

    Optional<ProviderPayoutSettings> findByStripeAccountId(String stripeAccountId);
}
