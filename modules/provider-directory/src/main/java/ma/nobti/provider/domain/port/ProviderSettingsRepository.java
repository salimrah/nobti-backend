package ma.nobti.provider.domain.port;

import ma.nobti.provider.domain.model.ProviderSettings;

import java.util.Optional;
import java.util.UUID;

public interface ProviderSettingsRepository {

    Optional<ProviderSettings> findByProviderId(UUID providerId);

    ProviderSettings save(ProviderSettings settings);
}
