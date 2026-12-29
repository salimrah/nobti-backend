package ma.nobti.provider.application.service;

import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.Clock;
import lombok.extern.slf4j.Slf4j;
import ma.nobti.provider.application.dto.AccessibilityRequest;
import ma.nobti.provider.application.dto.AddServiceRequest;
import ma.nobti.provider.application.dto.CreateProviderRequest;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.application.dto.ProviderServiceResponse;
import ma.nobti.provider.application.dto.ServiceCategoryResponse;
import ma.nobti.provider.domain.model.BusinessHours;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.model.ProviderFavorite;
import ma.nobti.provider.domain.model.ProviderRating;
import ma.nobti.provider.domain.port.service.ProviderFavoriteRepository;
import ma.nobti.provider.domain.port.service.BusinessHoursRepository;
import ma.nobti.provider.domain.port.service.ProviderProvisioningPort;
import ma.nobti.provider.domain.port.service.ProviderRatingRepository;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.provider.domain.port.service.ServiceCategoryRepository;
import ma.nobti.provider.domain.event.ProviderCreatedEvent;
import ma.nobti.provider.domain.event.ProviderRatedEvent;
import ma.nobti.provider.domain.event.ProviderStatusChangedEvent;
import ma.nobti.provider.domain.event.ProviderUpdatedEvent;
import ma.nobti.provider.domain.model.ProviderService;
import ma.nobti.provider.domain.model.OpeningWeek;
import ma.nobti.provider.domain.model.ProviderSettings;
import ma.nobti.provider.domain.model.ProviderStatus;
import ma.nobti.provider.domain.port.ProviderSettingsRepository;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.BusinessException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.provider.domain.port.ProviderSearchPort;
import ma.nobti.provider.domain.port.ProviderSubscriptionPort;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ProviderApplicationService {

    private final ProviderRepository providerRepository;
    private final ProviderRatingRepository ratingRepository;
    private final ProviderFavoriteRepository favoriteRepository;
    private final ServiceCategoryRepository serviceCategoryRepository;
    private final ProviderProvisioningPort provisioningPort;
    private final ProviderSubscriptionPort subscriptionPort;
    private final ProviderSearchPort providerSearchPort;
    private static final ProviderSettings DEFAULT_SETTINGS = ProviderSettings.defaults(null);

    private final BusinessHoursRepository businessHoursRepository;
    private final ProviderSettingsRepository settingsRepository;
    private final EventBus eventBus;
    private final ActivityLog activity;
    private final Clock clock;

    public ProviderApplicationService(
            ProviderRepository providerRepository,
            ProviderRatingRepository ratingRepository,
            ProviderFavoriteRepository favoriteRepository,
            ServiceCategoryRepository serviceCategoryRepository,
            ProviderProvisioningPort provisioningPort,
            ProviderSubscriptionPort subscriptionPort,
            ProviderSearchPort providerSearchPort,
            BusinessHoursRepository businessHoursRepository,
            ProviderSettingsRepository settingsRepository,
            EventBus eventBus,
            ActivityLog activity,
            Clock clock) {
        this.providerRepository = providerRepository;
        this.ratingRepository = ratingRepository;
        this.favoriteRepository = favoriteRepository;
        this.serviceCategoryRepository = serviceCategoryRepository;
        this.provisioningPort = provisioningPort;
        this.subscriptionPort = subscriptionPort;
        this.providerSearchPort = providerSearchPort;
        this.businessHoursRepository = businessHoursRepository;
        this.settingsRepository = settingsRepository;
        this.eventBus = eventBus;
        this.activity = activity;
        this.clock = clock;
    }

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
        return toResponse(saved);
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
        return toResponse(provider);
    }

    @Transactional(readOnly = true)
    public ProviderResponse getMyProvider(UUID userId) {
        log.debug("Fetching provider for user: {}", userId);
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> {
                    log.warn("No provider profile found for user: {}", userId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found");
                });
        return toResponse(provider);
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
        return toResponse(saved);
    }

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
    public PagedResponse<ProviderResponse> searchByCategory(String category, Pageable pageable) {
        return toPagedResponse(providerRepository.findByCategory(category, withoutSort(pageable)));
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProviderResponse> searchByText(String query, Pageable pageable) {
        return toPagedResponse(providerSearchPort.search(query, withoutSort(pageable)));
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProviderResponse> getAllActive(Pageable pageable) {
        return toPagedResponse(providerRepository.findAllActive(withoutSort(pageable)));
    }

    @Transactional(readOnly = true)
    public List<ProviderResponse> getCustomerFavorites(UUID customerId) {
        List<ProviderFavorite> favorites = favoriteRepository.findByCustomerId(customerId);
        if (favorites.isEmpty()) return List.of();
        List<UUID> providerIds = favorites.stream()
                .map(ProviderFavorite::getProviderId)
                .toList();
        Map<UUID, Provider> providerMap = providerRepository.findAllById(providerIds).stream()
                .collect(Collectors.toMap(Provider::getId, p -> p));
        return toResponses(favorites.stream()
                .map(fav -> providerMap.get(fav.getProviderId()))
                .filter(java.util.Objects::nonNull)
                .toList());
    }

    @Transactional(readOnly = true)
    public List<ServiceCategoryResponse> getAllCategories() {
        return serviceCategoryRepository.findAll().stream()
                .map(c -> new ServiceCategoryResponse(c.getId(), c.getName(), c.getDefaultDuration(), c.getDescription()))
                .toList();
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
        return toResponse(saved);
    }

    @Transactional
    public void approveProvider(UUID providerId) {
        log.info("Approving provider: {}", providerId);
        Provider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> {
                    log.warn("Provider not found for approval: {}", providerId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found");
                });
        ProviderStatus oldStatus = provider.getStatus();
        provider.setStatus(ProviderStatus.ACTIVE);
        provider.setRejectionReason(null);
        provider.setVerified(true);
        provider.setVerificationDate(Instant.now());
        providerRepository.save(provider);
        eventBus.publish(new ProviderStatusChangedEvent(providerId, provider.getUserId(), oldStatus, ProviderStatus.ACTIVE));
        log.info("Provider approved: {}", providerId);
    }

    @Transactional
    public void rejectProvider(UUID providerId, String reason) {
        log.info("Rejecting provider: {}", providerId);
        Provider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> {
                    log.warn("Provider not found for rejection: {}", providerId);
                    return new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found");
                });
        ProviderStatus oldStatus = provider.getStatus();
        provider.setStatus(ProviderStatus.REJECTED);
        provider.setRejectionReason(reason == null || reason.isBlank() ? null : reason.strip());
        providerRepository.save(provider);
        eventBus.publish(new ProviderStatusChangedEvent(providerId, provider.getUserId(), oldStatus, ProviderStatus.REJECTED));
        log.info("Provider rejected: {}", providerId);
    }

    /** The owner corrected the details; Nobti looks at the business once more. */
    @Transactional
    public ProviderResponse applyAgain(UUID userId) {
        Provider provider = providerRepository.findByUserId(userId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "No provider profile found"));
        if (provider.getStatus() != ProviderStatus.REJECTED) {
            throw new IllegalStateException("Only a rejected provider can apply again");
        }
        provider.setStatus(ProviderStatus.PENDING);
        provider.setRejectionReason(null);
        Provider saved = providerRepository.save(provider);
        eventBus.publish(new ProviderStatusChangedEvent(
                saved.getId(), userId, ProviderStatus.REJECTED, ProviderStatus.PENDING));
        log.info("Provider {} applies again", saved.getId());
        return toResponse(saved);
    }

    @Transactional
    public void suspendProvider(UUID providerId) {
        Provider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found"));
        ProviderStatus oldStatus = provider.getStatus();
        provider.setStatus(ProviderStatus.INACTIVE);
        providerRepository.save(provider);
        eventBus.publish(new ProviderStatusChangedEvent(providerId, provider.getUserId(), oldStatus, ProviderStatus.INACTIVE));
        log.info("Provider suspended by admin: {}", providerId);
    }

    @Transactional
    public void reactivateProvider(UUID providerId) {
        Provider provider = providerRepository.findById(providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider not found"));
        ProviderStatus oldStatus = provider.getStatus();
        provider.setStatus(ProviderStatus.ACTIVE);
        providerRepository.save(provider);
        eventBus.publish(new ProviderStatusChangedEvent(providerId, provider.getUserId(), oldStatus, ProviderStatus.ACTIVE));
        log.info("Provider reactivated by admin: {}", providerId);
    }

    @Transactional(readOnly = true)
    public List<ProviderResponse> getPendingProviders() {
        log.debug("Fetching pending providers");
        return toResponses(providerRepository.findByStatus(ProviderStatus.PENDING));
    }

    private ProviderResponse toResponse(Provider provider) {
        return toResponses(List.of(provider)).get(0);
    }

    /** Loads everything the responses need in one query each, however many providers there are. */
    private List<ProviderResponse> toResponses(List<Provider> providers) {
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

    /** The queries have a fixed order; a sort from the URL could name any column, or none that exists. */
    private static Pageable withoutSort(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }

    private PagedResponse<ProviderResponse> toPagedResponse(Page<Provider> page) {
        return PagedResponse.of(toResponses(page.getContent()), page.getNumber(), page.getSize(), page.getTotalElements());
    }
}
