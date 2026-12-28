package ma.nobti.provider.infra.listener;

import ma.nobti.shared.domain.event.DomainEvent;
import java.util.UUID;
import java.util.List;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import ma.nobti.provider.domain.event.ProviderCreatedEvent;
import ma.nobti.provider.domain.event.ProviderRatedEvent;
import ma.nobti.provider.domain.event.ProviderStatusChangedEvent;
import ma.nobti.provider.domain.event.ProviderUpdatedEvent;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.model.ProviderSearchView;
import ma.nobti.provider.domain.port.service.ProviderRatingRepository;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.provider.infra.ProviderSearchViewRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class ProviderSearchViewSyncListener implements EventTaskHandler<DomainEvent> {

    private final ProviderSearchViewRepository searchViewRepository;
    private final ProviderRatingRepository ratingRepository;
    private final ProviderRepository providerRepository;

    public ProviderSearchViewSyncListener(
            ProviderSearchViewRepository searchViewRepository,
            ProviderRatingRepository ratingRepository,
            ProviderRepository providerRepository) {
        this.searchViewRepository = searchViewRepository;
        this.ratingRepository = ratingRepository;
        this.providerRepository = providerRepository;
    }

    @Override
    public String name() {
        return "provider-search-view";
    }

    @Override
    public List<Class<? extends DomainEvent>> types() {
        return List.of(ProviderCreatedEvent.class, ProviderUpdatedEvent.class,
                ProviderStatusChangedEvent.class, ProviderRatedEvent.class);
    }

    /** Copies the current state, so the order of events does not matter. */
    @Override
    public void handle(DomainEvent event) {
        UUID providerId = switch (event) {
            case ProviderCreatedEvent e -> e.providerId();
            case ProviderUpdatedEvent e -> e.providerId();
            case ProviderStatusChangedEvent e -> e.providerId();
            case ProviderRatedEvent e -> e.providerId();
            default -> throw new IllegalArgumentException("Unexpected event: " + event.eventType());
        };
        providerRepository.findById(providerId).ifPresent(this::syncProvider);
    }

    private void syncProvider(Provider provider) {
        ProviderSearchView view = searchViewRepository.findById(provider.getId())
                .orElse(new ProviderSearchView());
        view.setId(provider.getId());
        view.setName(provider.getName());
        view.setCategory(provider.getCategory());
        view.setActive(provider.getStatus() == ma.nobti.provider.domain.model.ProviderStatus.ACTIVE);
        view.setUpdatedAt(Instant.now());

        double avg = ratingRepository.getAverageRating(provider.getId());
        long count = ratingRepository.countByProviderId(provider.getId());
        view.setRatingAverage(avg);
        view.setRatingCount((int) count);

        searchViewRepository.save(view);
    }
}
