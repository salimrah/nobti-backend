package ma.nobti.provider.infra.adapter;

import java.time.ZoneId;
import ma.nobti.provider.application.service.ProviderDiscoveryService;
import ma.nobti.queue.domain.port.BusinessHoursPort;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ProviderBusinessHoursAdapter implements BusinessHoursPort {

    private final ProviderDiscoveryService discoveryService;

    public ProviderBusinessHoursAdapter(ProviderDiscoveryService discoveryService) {
        this.discoveryService = discoveryService;
    }

    @Override
    public boolean isOpenNow(UUID providerId) {
        return discoveryService.isOpenNow(providerId);
    }

    @Override
    public ZoneId zoneOf(UUID providerId) {
        return discoveryService.zoneOf(providerId);
    }
}
