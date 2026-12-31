package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.OtpTemplate;

import java.util.Optional;

public interface OtpTemplateRepository {
    Optional<OtpTemplate> findByLocaleAndName(String locale, String name);
}
