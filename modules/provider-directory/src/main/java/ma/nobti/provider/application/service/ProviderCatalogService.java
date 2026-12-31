package ma.nobti.provider.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.nobti.provider.application.dto.AddServiceRequest;
import ma.nobti.provider.application.dto.ProviderServiceResponse;
import ma.nobti.provider.application.dto.ServiceCategoryResponse;
import ma.nobti.provider.domain.event.ProviderUpdatedEvent;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.model.ProviderService;
import ma.nobti.provider.domain.port.ProviderRepository;
import ma.nobti.provider.domain.port.ProviderSubscriptionPort;
import ma.nobti.provider.domain.port.ServiceCategoryRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.BusinessException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** The services a business offers. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProviderCatalogService {

    private final ProviderRepository providerRepository;
    private final ServiceCategoryRepository serviceCategoryRepository;
    private final ProviderSubscriptionPort subscriptionPort;
    private final EventBus eventBus;
    private final ActivityLog activity;

    @Transactional
    @CacheEvict(value = "providerDetails", allEntries = true)
    public ProviderServiceResponse addService(UUID userId, AddServiceRequest request) {
        log.info("Adding service for user: {}", userId);
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("No provider profile found for adding service by user: {}", userId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found");
                });

        int maxServices = subscriptionPort.maxServices(provider.getId());
        int currentServices = provider.getActiveServices().size();
        if (currentServices >= maxServices) {
            throw new BusinessException(ErrorCode.TIER_LIMIT_EXCEEDED,
                    "Your current plan allows a maximum of " + maxServices + " services. Upgrade to add more.");
        }

        provider.addService(request.name(), request.duration(), request.price(), request.category());
        Provider saved = providerRepository.save(provider);
        eventBus.publish(new ProviderUpdatedEvent(saved.getId()));

        // The newest is last. Its name does not find it, because two services can have the same one.
        var service = saved.getActiveServices().getLast();
        activity.record(ActivityEvent.of(ActivityName.SERVICE_ADDED, saved.getId(), null, null)
                .with("serviceId", service.getId()).with("price", service.getPrice())
                .with("minutes", minutes(service)));

        return new ProviderServiceResponse(
                service.getId(),
                service.getName(),
                service.getDuration(),
                service.getPrice(),
                service.getCategory(),
                service.isActive()
        );
    }

    private static Long minutes(ProviderService service) {
        return service.getDuration() == null ? null : service.getDuration().toMinutes();
    }

    /** Appointments that are booked already keep their length. */
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "providerDetails", allEntries = true),
            @CacheEvict(value = "services", allEntries = true)})
    public ProviderServiceResponse updateService(UUID userId, UUID serviceId, AddServiceRequest request) {
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found"));
        ProviderService service = provider.findService(serviceId)
                .filter(ProviderService::isActive)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_SERVICE_NOT_FOUND, "Service not found"));

        ActivityEvent change = ActivityEvent.of(ActivityName.SERVICE_CHANGED, provider.getId(), null, null)
                .with("serviceId", serviceId).with("oldPrice", service.getPrice()).with("oldMinutes", minutes(service));
        service.update(request.name(), request.duration(), request.price());
        activity.record(change.with("price", service.getPrice()).with("minutes", minutes(service)));
        if (request.category() != null) {
            service.setCategory(request.category());
        }
        providerRepository.save(provider);
        eventBus.publish(new ProviderUpdatedEvent(provider.getId()));
        return new ProviderServiceResponse(service.getId(), service.getName(), service.getDuration(),
                service.getPrice(), service.getCategory(), service.isActive());
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "services", key = "#providerId")
    public List<ProviderServiceResponse> getServices(UUID providerId) {
        log.debug("Fetching services for provider: {}", providerId);
        Provider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> {
                    log.warn("Provider not found for services: {}", providerId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found");
                });
        return provider.getActiveServices().stream()
                .map(s -> new ProviderServiceResponse(s.getId(), s.getName(), s.getDuration(), s.getPrice(), s.getCategory(), s.isActive()))
                .toList();
    }

    @Transactional
    @CacheEvict(value = "providerDetails", allEntries = true)
    public void removeService(UUID userId, UUID serviceId) {
        log.info("Removing service {} for user: {}", serviceId, userId);
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("No provider profile found for removing service by user: {}", userId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found");
                });

        provider.removeService(serviceId);
        Provider saved = providerRepository.save(provider);
        eventBus.publish(new ProviderUpdatedEvent(saved.getId()));
        activity.record(ActivityEvent.of(ActivityName.SERVICE_REMOVED, saved.getId(), null, null).with("serviceId", serviceId));
        log.info("Service {} removed from provider {}", serviceId, saved.getId());
    }

    @Transactional(readOnly = true)
    public List<ServiceCategoryResponse> getAllCategories() {
        return serviceCategoryRepository.findAll().stream()
                .map(c -> new ServiceCategoryResponse(c.getId(), c.getName(), c.getDefaultDuration(), c.getDescription()))
                .toList();
    }
}
