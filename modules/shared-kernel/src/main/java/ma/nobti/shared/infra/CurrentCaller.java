package ma.nobti.shared.infra;

import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** A stable id of the signed-in caller, for keys in Redis. */
public final class CurrentCaller {

    private CurrentCaller() {
    }

    public static Optional<String> id() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        return Optional.of(auth.getPrincipal() instanceof UserPrincipal user ? user.id().toString() : auth.getName());
    }
}
