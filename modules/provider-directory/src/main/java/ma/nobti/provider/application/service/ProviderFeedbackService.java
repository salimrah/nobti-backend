package ma.nobti.provider.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.domain.event.ProviderRatedEvent;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.model.ProviderFavorite;
import ma.nobti.provider.domain.model.ProviderRating;
import ma.nobti.provider.domain.port.ProviderFavoriteRepository;
import ma.nobti.provider.domain.port.ProviderRatingRepository;
import ma.nobti.provider.domain.port.ProviderRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Ratings and favorites of clients. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProviderFeedbackService {

    private final ProviderResponses responses;
    private final ProviderRepository providerRepository;
    private final ProviderRatingRepository ratingRepository;
    private final ProviderFavoriteRepository favoriteRepository;
    private final EventBus eventBus;
    private final ActivityLog activity;

    @Transactional(readOnly = true)
    public List<ProviderResponse> getCustomerFavorites(UUID customerId) {
        List<ProviderFavorite> favorites = favoriteRepository.findByCustomerId(customerId);
        if (favorites.isEmpty()) return List.of();
        List<UUID> providerIds = favorites.stream()
                .map(ProviderFavorite::getProviderId)
                .toList();
        Map<UUID, Provider> providerMap = providerRepository.findAllById(providerIds).stream()
                .collect(Collectors.toMap(Provider::getId, p -> p));
        return responses.toResponses(favorites.stream()
                .map(fav -> providerMap.get(fav.getProviderId()))
                .filter(java.util.Objects::nonNull)
                .toList());
    }

    @Transactional
    @CacheEvict(value = "ratings", key = "#providerId")
    public void rateProvider(UUID customerId, UUID providerId, int value, String comment) {
        log.info("Rating provider {} by customer {}: {} stars", providerId, customerId, value);
        Provider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> {
                    log.warn("Provider not found for rating: {}", providerId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found");
                });

        if (provider.getUserId().equals(customerId)) {
            throw new IllegalArgumentException("You cannot rate your own provider profile");
        }

        var existing = ratingRepository.findByProviderIdAndCustomerId(providerId, customerId);
        if (existing.isPresent()) {
            existing.get().update(value, comment);
        } else {
            ratingRepository.save(new ProviderRating(providerId, customerId, value, comment));
        }
        eventBus.publish(new ProviderRatedEvent(providerId, customerId, value));
        activity.record(ActivityEvent.of(ActivityName.REVIEW_WRITTEN, providerId, customerId, null)
                .with("stars", value).with("length", comment == null ? 0 : comment.length())
                .with("isChange", existing.isPresent()));
        log.info("Rating saved for provider {} by customer {}", providerId, customerId);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "ratings", key = "#providerId")
    public double getAverageRating(UUID providerId) {
        log.debug("Getting average rating for provider: {}", providerId);
        return ratingRepository.getAverageRating(providerId);
    }

    @Transactional
    public void toggleFavorite(UUID customerId, UUID providerId, boolean favorite) {
        log.info("Toggling favorite for provider {} by customer {}: {}", providerId, customerId, favorite);
        providerRepository.findById(providerId)
                .orElseThrow(() -> {
                    log.warn("Provider not found for favorite toggle: {}", providerId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found");
                });

        var existing = favoriteRepository.findByProviderIdAndCustomerId(providerId, customerId);
        if (favorite && existing.isEmpty()) {
            favoriteRepository.save(new ProviderFavorite(providerId, customerId));
            activity.record(ActivityEvent.of(ActivityName.FAVORITE_ADDED, providerId, customerId, null));
        } else if (!favorite && existing.isPresent()) {
            favoriteRepository.deleteByProviderIdAndCustomerId(providerId, customerId);
            activity.record(ActivityEvent.of(ActivityName.FAVORITE_REMOVED, providerId, customerId, null));
        }
        log.debug("Favorite toggled for provider {} by customer {}: {}", providerId, customerId, favorite);
    }

    @Transactional(readOnly = true)
    public boolean isFavorite(UUID customerId, UUID providerId) {
        log.debug("Checking favorite for provider {} by customer {}", providerId, customerId);
        return favoriteRepository.findByProviderIdAndCustomerId(providerId, customerId).isPresent();
    }
}
