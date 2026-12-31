package ma.nobti.provider.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.nobti.provider.application.dto.AccessibilityRequest;
import ma.nobti.provider.application.dto.CreateProviderRequest;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.domain.event.ProviderCreatedEvent;
import ma.nobti.provider.domain.event.ProviderUpdatedEvent;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.port.ProviderProvisioningPort;
import ma.nobti.provider.domain.port.ProviderRepository;
import ma.nobti.provider.domain.port.ProviderSubscriptionPort;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.BusinessException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** The profile of a business, as its owner and its clients see it. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProviderProfileService {

    private final ProviderResponses responses;
    private final ProviderRepository providerRepository;
    private final ProviderProvisioningPort provisioningPort;
    private final ProviderSubscriptionPort subscriptionPort;
    private final EventBus eventBus;
    private final ActivityLog activity;

    @Transactional
    @CacheEvict(value = "providers", allEntries = true)
    public ProviderResponse createProvider(UUID userId, CreateProviderRequest request) {
        log.info("Creating provider for user: {}", userId);
        if (providerRepository.findByUserId(userId).isPresent()) {
            throw new BusinessException(ErrorCode.PROVIDER_ALREADY_EXISTS, "User already has a provider profile");
        }
        Provider provider = Provider.create(userId, request.name(), request.category());
        provider.updateInfo(request.name(), request.description(), null, request.address(), request.category());
        if (request.timeZone() != null) {
            provider.changeTimeZone(request.timeZone());
        }
        if (request.latitude() != null && request.longitude() != null) {
            provider.setLocation(request.latitude(), request.longitude());
        }
        Provider saved = providerRepository.save(provider);
        subscriptionPort.createFree(saved.getId());
        provisioningPort.onProviderCreated(saved.getUserId(), request.firstName(), request.lastName());
        eventBus.publish(new ProviderCreatedEvent(saved.getId(), saved.getUserId()));
        activity.record(ActivityEvent.of(ActivityName.BUSINESS_REGISTERED, saved.getId(), null, null)
                .with("category", saved.getCategory()));
        log.info("Provider created: {} for user: {}", saved.getId(), userId);
        return responses.toResponse(saved);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "providerDetails", key = "#providerId")
    public ProviderResponse getProvider(UUID providerId) {
        log.debug("Fetching provider: {}", providerId);
        Provider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> {
                    log.warn("Provider not found: {}", providerId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found");
                });
        // Public discovery must not expose providers that are not yet approved (PENDING/REJECTED/
        // INACTIVE) or their coordinates. The owner uses /providers/self instead.
        if (!provider.isActive()) {
            log.debug("Hiding non-active provider {} from public discovery", providerId);
            throw new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found");
        }
        return responses.toResponse(provider);
    }

    @Transactional(readOnly = true)
    public ProviderResponse getMyProvider(UUID userId) {
        log.debug("Fetching provider for user: {}", userId);
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("No provider profile found for user: {}", userId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found");
                });
        return responses.toResponse(provider);
    }

    @Transactional
    @CacheEvict(value = "providerDetails", key = "#result.id()")
    public ProviderResponse updateProvider(UUID userId, CreateProviderRequest request) {
        log.info("Updating provider for user: {}", userId);
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("No provider profile found for update by user: {}", userId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found");
                });

        provider.updateInfo(request.name(), request.description(), null, request.address(), request.category());
        if (request.timeZone() != null) {
            provider.changeTimeZone(request.timeZone());
        }
        if (request.latitude() != null && request.longitude() != null) {
            provider.setLocation(request.latitude(), request.longitude());
        }

        Provider saved = providerRepository.save(provider);
        eventBus.publish(new ProviderUpdatedEvent(saved.getId()));
        log.info("Provider updated: {} for user: {}", saved.getId(), userId);
        return responses.toResponse(saved);
    }

    @Transactional
    @CacheEvict(value = "providerDetails", allEntries = true)
    public void togglePriorityQueue(UUID userId, boolean enabled) {
        log.info("Toggling priority queue for user {}: {}", userId, enabled);
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("No provider profile found for priority toggle by user: {}", userId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found");
                });
        provider.setPriorityQueueEnabled(enabled);
        providerRepository.save(provider);
        eventBus.publish(new ProviderUpdatedEvent(provider.getId()));
    }

    @Transactional
    @CacheEvict(value = "providerDetails", allEntries = true)
    public ProviderResponse updateAccessibility(UUID userId, AccessibilityRequest request) {
        log.info("Updating accessibility for user: {}", userId);
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("No provider profile found for accessibility update by user: {}", userId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found");
                });
        provider.setWheelchairAccessible(request.wheelchairAccessible());
        provider.setSignLanguage(request.signLanguage());
        provider.setSensoryFriendly(request.sensoryFriendly());
        provider.setUpdatedAt(Instant.now());
        Provider saved = providerRepository.save(provider);
        eventBus.publish(new ProviderUpdatedEvent(saved.getId()));
        return responses.toResponse(saved);
    }
}
