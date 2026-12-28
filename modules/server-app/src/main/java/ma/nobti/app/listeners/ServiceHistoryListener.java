package ma.nobti.app.listeners;

import java.util.List;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import ma.nobti.provider.domain.model.ProviderService;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import ma.nobti.user.domain.model.UserServiceHistory;
import ma.nobti.user.domain.port.UserServiceHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class ServiceHistoryListener implements EventTaskHandler<ClientServiceCompletedEvent> {

    private static final Logger log = LoggerFactory.getLogger(ServiceHistoryListener.class);

    private final UserServiceHistoryRepository historyRepository;
    private final ProviderRepository providerRepository;

    public ServiceHistoryListener(UserServiceHistoryRepository historyRepository, ProviderRepository providerRepository) {
        this.historyRepository = historyRepository;
        this.providerRepository = providerRepository;
    }

    @Override
    public String name() {
        return "service-history";
    }

    @Override
    public List<Class<? extends ClientServiceCompletedEvent>> types() {
        return List.of(ClientServiceCompletedEvent.class);
    }

    @Override
    public void handle(ClientServiceCompletedEvent event) {
        log.info("Service completed for client {} at provider {} - saving to history",
                event.clientId(), event.providerId());

        var provider = providerRepository.findById(event.providerId());
        String providerName = provider.map(p -> p.getName()).orElse("Unknown Provider");

        String serviceName = null;
        if (event.serviceId() != null && provider.isPresent()) {
            serviceName = provider.get().getServices().stream()
                    .filter(s -> s.getId().toString().equals(event.serviceId()))
                    .findFirst()
                    .map(ProviderService::getName)
                    .orElse(null);
        }

        UserServiceHistory history = new UserServiceHistory(
                event.clientId(),
                event.providerId(),
                providerName,
                event.serviceId(),
                serviceName,
                event.occurredAt()
        );

        historyRepository.save(history);
        log.debug("Saved service history entry for user {}", event.clientId());
    }
}
