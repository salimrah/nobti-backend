package ma.nobti.provider.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.payment.domain.port.ProviderServicePricePort;
import ma.nobti.provider.domain.model.ProviderService;
import ma.nobti.provider.domain.port.service.ProviderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ProviderServicePriceAdapter implements ProviderServicePricePort {

    private final ProviderRepository providerRepository;

    @Override
    @Transactional(readOnly = true) // the services are loaded lazily
    public Optional<BigDecimal> findActiveServicePrice(UUID providerId, UUID serviceId) {
        return providerRepository.findById(providerId)
                .flatMap(provider -> provider.findService(serviceId))
                .filter(ProviderService::isActive)
                .map(ProviderService::getPrice)
                .filter(Objects::nonNull);
    }
}
