package ma.nobti.media.domain.port;

import ma.nobti.media.domain.model.ProviderMedia;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProviderMediaRepository {
    ProviderMedia save(ProviderMedia media);
    Optional<ProviderMedia> findByIdAndProviderId(UUID id, UUID providerId);
    List<ProviderMedia> findByProviderIdOrderByMediaOrderAsc(UUID providerId);
    void delete(ProviderMedia media);
}
