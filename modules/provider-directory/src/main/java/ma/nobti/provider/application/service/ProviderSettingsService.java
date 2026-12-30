package ma.nobti.provider.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.provider.application.dto.ProviderSettingsRequest;
import ma.nobti.provider.application.dto.ProviderSettingsResponse;
import ma.nobti.provider.domain.model.ProviderSettings;
import ma.nobti.provider.domain.port.ProviderSettingsRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reads and updates per-provider configuration. Missing rows resolve to defaults and are only
 * persisted on the first update, so no row is required at onboarding.
 */
@Service
@RequiredArgsConstructor
public class ProviderSettingsService {

    private static final Set<String> SUPPORTED_LOCALES = Set.of("en", "fr", "es", "ar");

    private final ProviderSettingsRepository repository;
    private final ActivityLog activity;

    @Transactional(readOnly = true)
    public ProviderSettingsResponse get(UUID providerId) {
        return toResponse(repository.findByProviderId(providerId)
                .orElseGet(() -> ProviderSettings.defaults(providerId)));
    }

    @Transactional
    @CacheEvict(value = "providerDetails", key = "#providerId")
    public ProviderSettingsResponse update(UUID providerId, ProviderSettingsRequest request) {
        ProviderSettings settings = repository.findByProviderId(providerId)
                .orElseGet(() -> ProviderSettings.defaults(providerId));
        Map<String, Object> before = recorded(settings);
        settings.apply(
                request.maxPartySize(),
                request.walkInsEnabled(),
                request.appointmentsEnabled(),
                request.noShowGraceMinutes(),
                request.cancellationWindowMinutes(),
                request.autoFillEnabled(),
                request.loyaltyPointsPerVisit(),
                normalizeLocale(request.notificationLocale()));
        ProviderSettings saved = repository.save(settings);
        Map<String, Object> after = recorded(saved);
        if (!after.equals(before)) {
            activity.record(ActivityEvent.of(ActivityName.SETTINGS_CHANGED, providerId, null, null)
                    .with("old", before).with("new", after));
        }
        return toResponse(saved);
    }

    private static Map<String, Object> recorded(ProviderSettings s) {
        return Map.of("maxPartySize", s.getMaxPartySize(), "walkIns", s.isWalkInsEnabled(),
                "appointments", s.isAppointmentsEnabled(), "graceMinutes", s.getNoShowGraceMinutes(),
                "cancelMinutes", s.getCancellationWindowMinutes(), "autoFill", s.isAutoFillEnabled(),
                "pointsPerVisit", s.getLoyaltyPointsPerVisit());
    }

    private String normalizeLocale(String locale) {
        if (locale == null || locale.isBlank()) {
            return ProviderSettings.DEFAULT_LOCALE;
        }
        String normalized = locale.trim().toLowerCase();
        return SUPPORTED_LOCALES.contains(normalized) ? normalized : ProviderSettings.DEFAULT_LOCALE;
    }

    private ProviderSettingsResponse toResponse(ProviderSettings s) {
        return new ProviderSettingsResponse(
                s.getProviderId().toString(),
                s.getMaxPartySize(),
                s.isWalkInsEnabled(),
                s.isAppointmentsEnabled(),
                s.getNoShowGraceMinutes(),
                s.getCancellationWindowMinutes(),
                s.isAutoFillEnabled(),
                s.getLoyaltyPointsPerVisit(),
                s.getNotificationLocale());
    }
}
