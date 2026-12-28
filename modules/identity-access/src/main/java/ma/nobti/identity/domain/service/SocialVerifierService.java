package ma.nobti.identity.domain.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.SocialProvider;
import ma.nobti.shared.DomainService;
import org.springframework.beans.factory.ObjectProvider;

@DomainService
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
