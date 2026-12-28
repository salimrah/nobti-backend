package ma.nobti.qa.domain.port;

import ma.nobti.qa.domain.model.ProviderQuestion;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProviderQuestionRepository {
    ProviderQuestion save(ProviderQuestion question);
    Optional<ProviderQuestion> findByIdAndProviderId(UUID id, UUID providerId);
    List<ProviderQuestion> findByProviderIdOrderByCreatedAtDesc(UUID providerId);
    List<ProviderQuestion> findByUserId(UUID userId);
}
