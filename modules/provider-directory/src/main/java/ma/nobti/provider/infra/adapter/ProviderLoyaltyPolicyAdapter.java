package ma.nobti.provider.infra.adapter;

import lombok.RequiredArgsConstructor;
import ma.nobti.config.FeatureFlags;
import ma.nobti.loyalty.domain.port.ProviderLoyaltyPolicyPort;
import ma.nobti.provider.domain.model.ProviderSettings;
import ma.nobti.provider.domain.port.ProviderSettingsRepository;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProviderLoyaltyPolicyAdapter implements ProviderLoyaltyPolicyPort {

    private final ProviderSettingsRepository repository;
    private final FeatureFlags featureFlags;

    @Override
    public int pointsPerVisit(UUID providerId) {
        if (!featureFlags.isEnabled("providerSettings", true)) {
            return ProviderSettings.DEFAULT_LOYALTY_POINTS_PER_VISIT;
        }
        return repository.findByProviderId(providerId)
                .map(ProviderSettings::getLoyaltyPointsPerVisit)
                .orElse(ProviderSettings.DEFAULT_LOYALTY_POINTS_PER_VISIT);
    }
}
