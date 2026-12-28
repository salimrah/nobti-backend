package ma.nobti.identity.domain.service;

import ma.nobti.identity.domain.model.SocialProvider;

public interface SocialProviderVerifier {
    SocialProfile verify(String token);
    boolean supports(SocialProvider provider);
}
