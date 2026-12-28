package ma.nobti.identity.domain.service;

import ma.nobti.identity.domain.model.AuthMethod;

public interface Authenticator<RQ, RS> {
    boolean supports(AuthMethod method);
    RS authenticate(RQ request);
}
