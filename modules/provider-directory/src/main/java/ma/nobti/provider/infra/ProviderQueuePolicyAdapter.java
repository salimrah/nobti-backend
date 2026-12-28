package ma.nobti.provider.infra;

import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.provider.domain.model.Provider;
import lombok.RequiredArgsConstructor;
import ma.nobti.config.FeatureFlags;
import ma.nobti.provider.domain.model.ProviderSettings;
import ma.nobti.provider.domain.port.ProviderSettingsRepository;
import ma.nobti.queue.domain.port.service.ProviderQueuePolicyPort;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProviderQueuePolicyAdapter implements ProviderQueuePolicyPort {

    private final ProviderSettingsRepository repository;
    private final ProviderRepository providers;
    private final FeatureFlags featureFlags;

    @Override
    public QueuePolicy policy(UUID providerId) {
        boolean priorityEnabled = providers.findById(providerId)
                .map(Provider::isPriorityQueueEnabled).orElse(false);
        // Platform-level kill switch: disabling `features.providerSettings` restores permissive behaviour.
        if (!featureFlags.isEnabled("providerSettings", true)) {
            return new QueuePolicy(ProviderSettings.DEFAULT_MAX_PARTY_SIZE, true, priorityEnabled);
        }
        return repository.findByProviderId(providerId)
                .map(s -> new QueuePolicy(s.getMaxPartySize(), s.isWalkInsEnabled(), priorityEnabled))
                .orElseGet(() -> new QueuePolicy(ProviderSettings.DEFAULT_MAX_PARTY_SIZE, true, priorityEnabled));
    }
}
