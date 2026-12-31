package ma.nobti.provider.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.domain.event.ProviderStatusChangedEvent;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.model.ProviderStatus;
import ma.nobti.provider.domain.port.ProviderRepository;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Whether a business may be on Nobti: approval, refusal and suspension. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProviderApprovalService {

    private final ProviderResponses responses;
    private final ProviderRepository providerRepository;
    private final EventBus eventBus;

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
        return responses.toResponse(saved);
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
        return responses.toResponses(providerRepository.findByStatus(ProviderStatus.PENDING));
    }
}
