package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.model.AuthMethod;

public interface Authenticator<RQ, RS> {
    boolean supports(AuthMethod method);
    RS authenticate(RQ request);
}
