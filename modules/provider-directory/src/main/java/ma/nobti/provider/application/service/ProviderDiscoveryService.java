package ma.nobti.provider.application.service;

import ma.nobti.provider.application.dto.NearbyProviderResponse;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.port.service.BusinessHoursRepository;
import ma.nobti.provider.domain.port.service.ProviderDistanceProjection;
import ma.nobti.provider.domain.port.service.ProviderRatingRepository;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.shared.application.dto.PagedResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProviderDiscoveryService {

    private final ProviderRepository providerRepository;
    private final ProviderRatingRepository ratingRepository;
    private final BusinessHoursRepository businessHoursRepository;
    private final Clock clock;

    public ProviderDiscoveryService(ProviderRepository providerRepository,
                                    ProviderRatingRepository ratingRepository,
                                    BusinessHoursRepository businessHoursRepository,
                                    Clock clock) {
        this.clock = clock;
        this.providerRepository = providerRepository;
        this.ratingRepository = ratingRepository;
        this.businessHoursRepository = businessHoursRepository;
    }

    private PagedResponse<NearbyProviderResponse> buildNearbyResponse(
            Page<ProviderDistanceProjection> idAndDistancePage) {
        List<UUID> ids = idAndDistancePage.stream()
                .map(ProviderDistanceProjection::getId)
                .toList();
        Map<UUID, Double> distances = idAndDistancePage.stream()
                .collect(Collectors.toMap(ProviderDistanceProjection::getId, ProviderDistanceProjection::getDistanceKm));

        Map<UUID, Provider> byId = providerRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Provider::getId, provider -> provider));

        Map<UUID, Double> avgRatings = ratingRepository.getAverageRatings(ids);
        Map<UUID, Integer> ratingCounts = ratingRepository.countRatingsByProviderIds(ids);

        List<NearbyProviderResponse> content = ids.stream() // keeps the nearest first
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(p -> new NearbyProviderResponse(
                        p.getId(), p.getUserId(), p.getName(), p.getDescription(),
                        p.getLogoUrl(), p.getAddress(), p.getLatitude(), p.getLongitude(),
                        p.getCategory(), p.getStatus(), p.isVerified(),
                        avgRatings.getOrDefault(p.getId(), 0.0),
                        ratingCounts.getOrDefault(p.getId(), 0),
                        distances.getOrDefault(p.getId(), 0.0)
                ))
                .toList();

        return PagedResponse.of(content, idAndDistancePage.getNumber(),
                idAndDistancePage.getSize(), idAndDistancePage.getTotalElements());
    }

    @Transactional(readOnly = true)
    public PagedResponse<NearbyProviderResponse> findNearby(BigDecimal lat, BigDecimal lon, double radiusKm, Pageable pageable) {
        Page<ProviderDistanceProjection> idAndDistancePage = providerRepository.findNearbyIds(
                lat.doubleValue(), lon.doubleValue(), radiusKm,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return buildNearbyResponse(idAndDistancePage);
    }

    @Transactional(readOnly = true)
    public boolean isOpenNow(UUID providerId) {
        ZonedDateTime now = clock.instant().atZone(zoneOf(providerId));
        return businessHoursRepository.findByProviderIdAndDayOfWeek(providerId, now.getDayOfWeek().getValue())
                .map(hours -> hours.isOpenNow(now.toLocalTime()))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public ZoneId zoneOf(UUID providerId) {
        return ZoneId.of(providerRepository.findById(providerId)
                .map(Provider::getTimeZone).orElse(Provider.DEFAULT_TIME_ZONE));
    }
}
