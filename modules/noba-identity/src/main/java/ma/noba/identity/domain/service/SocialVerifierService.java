package ma.noba.identity.domain.service;

import lombok.RequiredArgsConstructor;
import ma.noba.identity.domain.model.SocialProvider;
import ma.noba.shared.DomainService;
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
