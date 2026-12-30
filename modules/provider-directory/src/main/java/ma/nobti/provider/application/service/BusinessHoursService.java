package ma.nobti.provider.application.service;

import ma.nobti.provider.application.dto.BusinessHoursRequest;
import ma.nobti.provider.application.dto.DayHours;
import ma.nobti.provider.domain.model.BusinessHours;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.port.service.BusinessHoursRepository;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.ValidationException;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class BusinessHoursService {

    private static final Map<Integer, String> DAY_NAMES = Map.of(
            1, "Monday", 2, "Tuesday", 3, "Wednesday",
            4, "Thursday", 5, "Friday", 6, "Saturday", 7, "Sunday"
    );

    private final BusinessHoursRepository businessHoursRepository;
    private final ProviderRepository providerRepository;
    private final ActivityLog activity;

    public BusinessHoursService(BusinessHoursRepository businessHoursRepository, ProviderRepository providerRepository,
                                ActivityLog activity) {
        this.businessHoursRepository = businessHoursRepository;
        this.providerRepository = providerRepository;
        this.activity = activity;
    }

    @Transactional
    @CacheEvict(value = "providerDetails", key = "#providerId")
    public List<DayHours> setBusinessHours(UUID providerId, BusinessHoursRequest request) {
        providerRepository.findById(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found"));

        Map<String, Object> before = recorded(businessHoursRepository.findByProviderId(providerId));
        businessHoursRepository.deleteByProviderId(providerId);

        for (var d : request.days()) {
            if (!d.closed() && d.opensAt() != null && d.closesAt() != null && !d.opensAt().isBefore(d.closesAt())) {
                throw new ValidationException(ErrorCode.VALIDATION_ERROR,
                        "opensAt must be before closesAt on " + d.dayOfWeek());
            }
        }

        List<BusinessHours> hours = request.days().stream()
                .map(d -> d.closed()
                        ? BusinessHours.closedDay(providerId, d.dayOfWeek())
                        : BusinessHours.workingDay(providerId, d.dayOfWeek(), d.opensAt(), d.closesAt()))
                .toList();

        List<BusinessHours> saved = businessHoursRepository.persistAll(hours);
        Map<String, Object> after = recorded(saved);
        if (!after.equals(before)) {
            activity.record(ActivityEvent.of(ActivityName.HOURS_CHANGED, providerId, null, null)
                    .with("old", before).with("new", after));
        }
        return saved.stream().map(this::toResponse).toList();
    }

    /** By day of the week, such as 1: "09:00-18:00". Closed days are left out. */
    private static Map<String, Object> recorded(List<BusinessHours> hours) {
        Map<String, Object> open = new TreeMap<>();
        hours.stream().filter(day -> !day.isClosed() && day.getOpensAt() != null && day.getClosesAt() != null)
                .forEach(day -> open.put(String.valueOf(day.getDayOfWeek()), day.getOpensAt() + "-" + day.getClosesAt()));
        return open;
    }

    @Transactional(readOnly = true)
    public List<DayHours> getBusinessHours(UUID providerId) {
        providerRepository.findById(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found"));

        Map<Integer, BusinessHours> existing = businessHoursRepository.findByProviderId(providerId).stream()
                .collect(java.util.stream.Collectors.toMap(BusinessHours::getDayOfWeek, h -> h));

        return java.util.Arrays.stream(DayOfWeek.values())
                .map(dow -> {
                    int dayNum = dow.getValue();
                    BusinessHours hours = existing.get(dayNum);
                    if (hours != null) {
                        return toResponse(hours);
                    }
                    return new DayHours(dayNum, DAY_NAMES.get(dayNum), null, null, true);
                })
                .toList();
    }

    /** For everyone, so only while the provider is active. */
    @Transactional(readOnly = true)
    public List<DayHours> getPublicHours(UUID providerId) {
        providerRepository.findById(providerId).filter(Provider::isActive)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found"));
        return getBusinessHours(providerId);
    }

    private DayHours toResponse(BusinessHours hours) {
        return new DayHours(
                hours.getDayOfWeek(),
                DAY_NAMES.get(hours.getDayOfWeek()),
                hours.getOpensAt(),
                hours.getClosesAt(),
                hours.isClosed()
        );
    }
}
