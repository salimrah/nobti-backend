package ma.nobti.provider.domain.port.service;

import ma.nobti.provider.domain.model.BusinessHours;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BusinessHoursRepository {

    List<BusinessHours> persistAll(List<BusinessHours> hours);

    List<BusinessHours> findByProviderId(UUID providerId);

    Optional<BusinessHours> findByProviderIdAndDayOfWeek(UUID providerId, int dayOfWeek);

    List<BusinessHours> findByProviderIdInAndDayOfWeek(Collection<UUID> providerIds, int dayOfWeek);

    void deleteByProviderId(UUID providerId);
}
