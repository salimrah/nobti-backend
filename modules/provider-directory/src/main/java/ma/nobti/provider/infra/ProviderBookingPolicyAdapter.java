package ma.nobti.provider.infra;

import java.util.Optional;
import java.time.ZoneId;
import java.time.Duration;
import org.springframework.transaction.annotation.Transactional;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.provider.domain.model.ProviderService;
import ma.nobti.provider.domain.model.Provider;
import lombok.RequiredArgsConstructor;
import ma.nobti.booking.domain.port.service.ProviderBookingPolicyPort;
import ma.nobti.config.FeatureFlags;
import ma.nobti.provider.domain.model.ProviderSettings;
import ma.nobti.provider.domain.port.ProviderSettingsRepository;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProviderBookingPolicyAdapter implements ProviderBookingPolicyPort {

    private final ProviderSettingsRepository repository;
    private final ProviderRepository providers;
    private final FeatureFlags featureFlags;

    @Override
    public BookingPolicy policy(UUID providerId) {
        Provider provider = providers.findById(providerId).orElse(null);
        boolean active = provider != null && provider.isActive();
        ZoneId zone = ZoneId.of(provider != null ? provider.getTimeZone() : Provider.DEFAULT_TIME_ZONE);
        if (!featureFlags.isEnabled("providerSettings", true)) {
            return new BookingPolicy(active, ProviderSettings.DEFAULT_CANCELLATION_WINDOW_MINUTES, zone);
        }
        return repository.findByProviderId(providerId)
                .map(s -> new BookingPolicy(active && s.isAppointmentsEnabled(), s.getCancellationWindowMinutes(), zone))
                .orElseGet(() -> new BookingPolicy(active, ProviderSettings.DEFAULT_CANCELLATION_WINDOW_MINUTES, zone));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Duration> serviceDuration(UUID providerId, UUID serviceId) {
        return providers.findById(providerId)
                .flatMap(provider -> provider.findService(serviceId))
                .filter(ProviderService::isActive)
                .map(ProviderService::getDuration)
                .filter(duration -> duration.isPositive());
    }
}
