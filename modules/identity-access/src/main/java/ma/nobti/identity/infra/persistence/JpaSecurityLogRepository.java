package ma.nobti.identity.infra.persistence;

import ma.nobti.identity.domain.model.SecurityLog;
import ma.nobti.identity.domain.port.SecurityLogRepository;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaSecurityLogRepository extends JpaRepository<SecurityLog, Long>, SecurityLogRepository {
}
