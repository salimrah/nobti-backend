package ma.nobti.employee.infra;

import ma.nobti.employee.domain.model.ProviderEmployee;
import ma.nobti.employee.domain.port.EmployeeRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JpaEmployeeRepository extends JpaRepository<ProviderEmployee, UUID>, EmployeeRepository {

    List<ProviderEmployee> findByProviderIdOrderByNameAsc(UUID providerId);

    List<ProviderEmployee> findByProviderIdAndIsActiveOrderByNameAsc(UUID providerId, boolean isActive);
}
