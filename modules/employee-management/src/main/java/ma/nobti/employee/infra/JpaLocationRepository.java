package ma.nobti.employee.infra;

import ma.nobti.employee.domain.model.ProviderLocation;
import ma.nobti.employee.domain.port.LocationRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JpaLocationRepository extends JpaRepository<ProviderLocation, UUID>, LocationRepository {
    List<ProviderLocation> findByProviderIdOrderByNameAsc(UUID providerId);
    List<ProviderLocation> findByProviderIdAndIsActiveOrderByNameAsc(UUID providerId, boolean isActive);
}
