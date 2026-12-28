package ma.nobti.provider.domain.port.service;

import ma.nobti.provider.domain.model.ProviderRating;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ProviderRatingRepository {

    ProviderRating save(ProviderRating rating);
    Optional<ProviderRating> findById(UUID id);

    Optional<ProviderRating> findByProviderIdAndCustomerId(UUID providerId, UUID customerId);

    List<ProviderRating> findByProviderId(UUID providerId);

    long countByProviderId(UUID providerId);

    double getAverageRating(UUID providerId);

    Map<UUID, Double> getAverageRatings(List<UUID> providerIds);

    Map<UUID, Integer> countRatingsByProviderIds(List<UUID> providerIds);
}
