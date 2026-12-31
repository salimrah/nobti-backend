package ma.nobti.identity.infra.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ma.nobti.identity.domain.service.RateLimiterService;
import ma.nobti.shared.domain.exception.ErrorResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.util.Set;

/**
 * Limits auth requests per client IP and endpoint.
 *
 * <p>Must run after {@code ForwardedHeaderFilter} (order 0): before it, the remote address is the
 * reverse proxy, and all users would share one limit.
 */
@Component
@Order(AuthRateLimitFilter.ORDER)
@EnableConfigurationProperties(AuthRateLimitProperties.class)
public class AuthRateLimitFilter extends OncePerRequestFilter {

    public static final int ORDER = 1;

    private static final String PREFIX = "/api/v1/auth/";
    private static final String REFRESH = "token/refresh";
    private static final String MFA_VERIFY = "2fa/verify";

    /** Endpoints with their own counter. All other paths share one, so made-up paths gain nothing. */
    private static final Set<String> COUNTED_SEPARATELY = Set.of(
            "login", "signup", "otp/start", "otp/verify", "oauth/verify", "forgot-password", "reset-password",
            "verify-email", "resend-verification", REFRESH, MFA_VERIFY);

    private final RateLimiterService rateLimiter;
    private final AuthRateLimitProperties limits;
    private final ObjectMapper objectMapper;

    public AuthRateLimitFilter(RateLimiterService rateLimiter, AuthRateLimitProperties limits,
                               ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.limits = limits;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return HttpMethod.OPTIONS.matches(request.getMethod()) || !path(request).startsWith(PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = path(request);
        String endpoint = path.substring(PREFIX.length());
        if (!COUNTED_SEPARATELY.contains(endpoint)) {
            endpoint = "other";
        }
        if (rateLimiter.tryConsume("rl:ip:" + request.getRemoteAddr() + ":" + endpoint, 1, limitFor(endpoint))) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", "60");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ErrorResponse.of("RATE_LIMIT_EXCEEDED",
                "Too many requests. Try again in a minute.", path));
    }

    private long limitFor(String endpoint) {
        return switch (endpoint) {
            case REFRESH -> limits.refresh();
            case MFA_VERIFY -> limits.mfaVerify();
            default -> limits.perEndpoint();
        };
    }

    /** The decoded path, as the controllers see it; the raw one could hide "auth" as "%61uth". */
    private static String path(HttpServletRequest request) {
        return UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    }
}
