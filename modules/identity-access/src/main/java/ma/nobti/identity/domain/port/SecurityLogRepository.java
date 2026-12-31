package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.SecurityLog;

public interface SecurityLogRepository {
    SecurityLog save(SecurityLog securityLog);
}
