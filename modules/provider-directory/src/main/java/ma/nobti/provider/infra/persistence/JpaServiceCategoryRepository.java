package ma.nobti.provider.infra.persistence;

import ma.nobti.provider.domain.model.ServiceCategory;
import ma.nobti.provider.domain.port.ServiceCategoryRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JpaServiceCategoryRepository extends JpaRepository<ServiceCategory, UUID>, ServiceCategoryRepository {

    Optional<ServiceCategory> findByName(String name);
}
