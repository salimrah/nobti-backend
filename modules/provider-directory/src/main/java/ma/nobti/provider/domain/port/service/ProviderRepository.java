package ma.nobti.provider.domain.port.service;

import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.model.ProviderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProviderRepository {

    Provider save(Provider provider);

    Optional<Provider> findById(UUID id);

    Optional<Provider> findByUserId(UUID userId);

    List<Provider> findAllById(Iterable<UUID> ids);

    List<Provider> findAllActive();

    Page<Provider> findAllActive(Pageable pageable);

    Page<Provider> findByCategory(String category, Pageable pageable);

    /** Server-side text search over active providers (name/description). */
    Page<Provider> searchActive(String query, Pageable pageable);

    /** Admin view: every status, filtered by text and optional status. */
    Page<Provider> adminSearch(String query, ProviderStatus status, Pageable pageable);

    /** Active providers within the radius, nearest first. */
    Page<ProviderDistanceProjection> findNearbyIds(double lat, double lon, double radiusKm, Pageable pageable);

    List<Provider> findAll();

    List<Provider> findByStatus(ProviderStatus status);

    long countByStatus(ProviderStatus status);
}
