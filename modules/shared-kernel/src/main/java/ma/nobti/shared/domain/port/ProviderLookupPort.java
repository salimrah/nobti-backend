package ma.nobti.shared.domain.port;

import java.util.Optional;
import java.util.UUID;

/** Finds a business by its owner, and the other way round. Implemented by the provider module. */
public interface ProviderLookupPort {
    Optional<UUID> findProviderIdByUserId(UUID userId);

    /** The owner of the business. */
    Optional<UUID> findUserIdByProviderId(UUID providerId);

    /** Display name of a provider, for read models that would otherwise show a raw id. */
    Optional<String> findProviderName(UUID providerId);
}
