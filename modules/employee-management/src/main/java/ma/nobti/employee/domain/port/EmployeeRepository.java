package ma.nobti.employee.domain.port;

import ma.nobti.employee.domain.model.ProviderEmployee;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmployeeRepository {
    ProviderEmployee save(ProviderEmployee employee);
    Optional<ProviderEmployee> findByIdAndProviderId(UUID id, UUID providerId);
    List<ProviderEmployee> findByProviderId(UUID providerId);
    List<ProviderEmployee> findByProviderIdAndIsActive(UUID providerId, boolean isActive);
    void delete(ProviderEmployee employee);
}
