package ma.nobti.provider.domain.port;

import ma.nobti.provider.domain.model.ProviderSettings;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProviderSettingsRepository {

    Optional<ProviderSettings> findByProviderId(UUID providerId);

    List<ProviderSettings> findByProviderIdIn(Collection<UUID> providerIds);

    ProviderSettings save(ProviderSettings settings);
}
