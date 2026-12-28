package ma.nobti.identity.domain.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.AuthMethod;
import ma.nobti.identity.application.AuthToken;
import ma.nobti.shared.DomainService;

import java.util.List;


@DomainService
@RequiredArgsConstructor
public class AuthenticationService {

    private final List<Authenticator<?, AuthToken>> authenticators;

    @SuppressWarnings("unchecked")
    public AuthToken authenticate(AuthMethod method, Object request) {
        var a = authenticators.stream().filter(x -> x.supports(method)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported method"));
        return ((Authenticator<Object, AuthToken>) a).authenticate(request);
    }
}