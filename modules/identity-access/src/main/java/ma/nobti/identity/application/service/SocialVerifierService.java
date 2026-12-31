package ma.nobti.identity.application.service;

import ma.nobti.identity.domain.port.SocialProfile;
import ma.nobti.identity.domain.port.SocialProviderVerifier;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.SocialProvider;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.ObjectProvider;

@Service
@RequiredArgsConstructor
public class SocialVerifierService {

    /** Empty when no provider is configured. */
    private final ObjectProvider<SocialProviderVerifier> verifiers;

    public SocialProfile verify(SocialProvider provider, String token) {
        return verifiers.orderedStream()
                .filter(v -> v.supports(provider))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported social provider: " + provider))
                .verify(token);
    }

}
