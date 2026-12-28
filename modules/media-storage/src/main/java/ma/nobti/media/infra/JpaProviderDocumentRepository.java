package ma.nobti.media.infra;

import ma.nobti.media.domain.model.ProviderDocument;
import ma.nobti.media.domain.port.ProviderDocumentRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JpaProviderDocumentRepository
        extends JpaRepository<ProviderDocument, UUID>, ProviderDocumentRepository {

    @Override
    List<ProviderDocument> findByProviderIdOrderByCreatedAtDesc(UUID providerId);

    @Override
    List<ProviderDocument> findByStatusOrderByCreatedAtAsc(String status);

    @Override
    boolean existsByObjectKey(String objectKey);
}
