package ma.nobti.identity.infra.persistence;

import ma.nobti.identity.domain.model.OtpTemplate;
import ma.nobti.identity.domain.port.OtpTemplateRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaOtpTemplateRepository extends JpaRepository<OtpTemplate, UUID>, OtpTemplateRepository {
}
