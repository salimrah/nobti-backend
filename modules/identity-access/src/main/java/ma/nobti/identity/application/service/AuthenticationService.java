package ma.nobti.identity.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.model.AuthMethod;
import ma.nobti.identity.application.dto.AuthToken;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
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