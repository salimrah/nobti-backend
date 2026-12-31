package ma.nobti.shared.infra.persistence;

import ma.nobti.shared.domain.model.ApiKey;
import ma.nobti.shared.domain.port.ApiKeyRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface JpaApiKeyRepository extends JpaRepository<ApiKey, UUID>, ApiKeyRepository {

    Optional<ApiKey> findByKeyHash(String keyHash);
}
