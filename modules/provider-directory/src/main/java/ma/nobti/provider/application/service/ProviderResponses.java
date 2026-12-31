package ma.nobti.provider.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.domain.model.BusinessHours;
import ma.nobti.provider.domain.model.OpeningWeek;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.model.ProviderSettings;
import ma.nobti.provider.domain.port.BusinessHoursRepository;
import ma.nobti.provider.domain.port.ProviderRatingRepository;
import ma.nobti.provider.domain.port.ProviderSettingsRepository;
import ma.nobti.provider.domain.port.ProviderSubscriptionPort;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Builds the answers about businesses. */
@Component
@RequiredArgsConstructor
public class ProviderResponses {

    private static final ProviderSettings DEFAULT_SETTINGS = ProviderSettings.defaults(null);

    private final ProviderRatingRepository ratingRepository;
    private final ProviderSubscriptionPort subscriptionPort;
    private final BusinessHoursRepository businessHoursRepository;
    private final ProviderSettingsRepository settingsRepository;
    private final Clock clock;

    public ProviderResponse toResponse(Provider provider) {
        return toResponses(List.of(provider)).get(0);
    }

    /** Loads everything the responses need in one query each, however many providers there are. */
    public List<ProviderResponse> toResponses(List<Provider> providers) {
        if (providers.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = providers.stream().map(Provider::getId).toList();
        Map<UUID, String> tiers = subscriptionPort.tiers(ids);
        Map<UUID, Double> avgRatings = ratingRepository.getAverageRatings(ids);
        Map<UUID, Integer> ratingCounts = ratingRepository.countRatingsByProviderIds(ids);
        Map<UUID, List<BusinessHours>> hours = businessHoursRepository.findByProviderIdIn(ids).stream()
                .collect(Collectors.groupingBy(BusinessHours::getProviderId));
        Map<UUID, ProviderSettings> settings = settingsRepository.findByProviderIdIn(ids).stream()
                .collect(Collectors.toMap(ProviderSettings::getProviderId, one -> one));
        return providers.stream()
                .map(provider -> {
                    OpeningWeek week = new OpeningWeek(hours.getOrDefault(provider.getId(), List.of()));
                    ZonedDateTime now = clock.instant().atZone(ZoneId.of(provider.getTimeZone()));
                    ProviderSettings rules = settings.getOrDefault(provider.getId(), DEFAULT_SETTINGS);
                    return new ProviderResponse(
                        provider.getId(),
                        provider.getUserId(),
                        provider.getName(),
                        provider.getDescription(),
                        provider.getLogoUrl(),
                        provider.getAddress(),
                        provider.getLatitude(),
                        provider.getLongitude(),
                        provider.getCategory(),
                        provider.getStatus(),
                        provider.isVerified(),
                        provider.isPriorityQueueEnabled(),
                        provider.isWheelchairAccessible(),
                        provider.isSignLanguage(),
                        provider.isSensoryFriendly(),
                        tiers.get(provider.getId()),
                        avgRatings.getOrDefault(provider.getId(), 0.0),
                        ratingCounts.getOrDefault(provider.getId(), 0),
                        week.isOpen(now),
                        provider.getTimeZone(),
                        week.nextOpening(now),
                        rules.isAppointmentsEnabled(),
                        rules.isWalkInsEnabled(),
                        provider.getRejectionReason());
                })
                .toList();
    }
}
