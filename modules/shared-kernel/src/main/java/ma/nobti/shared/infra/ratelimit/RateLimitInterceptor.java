package ma.nobti.shared.infra.ratelimit;

import org.springframework.web.servlet.HandlerMapping;
import ma.nobti.shared.infra.CurrentCaller;
import java.util.Comparator;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ma.nobti.shared.domain.exception.ErrorResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Instant;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class RateLimitInterceptor implements HandlerInterceptor {

    private final ApiRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final RateLimitProperties rateLimitProperties;

    public RateLimitInterceptor(ApiRateLimiter rateLimiter, ObjectMapper objectMapper,
                                RateLimitProperties rateLimitProperties) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.rateLimitProperties = rateLimitProperties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // The route, such as /api/v1/providers/{id}: a request must not get a new allowance per id or spelling.
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String route = pattern == null ? "unknown" : pattern.toString();

        RateLimitConfig limit = findMatchingConfig(route, rateLimitProperties.getLimits());
        if (limit == null || !limit.enabled()) {
            return true;
        }

        // ForwardedHeaderFilter has already put the address reported by the reverse proxy here.
        String caller = CurrentCaller.id().orElseGet(request::getRemoteAddr);
        ApiRateLimiter.Usage usage = rateLimiter.count(caller + ":" + request.getMethod() + ":" + route,
                limit.maxRequests(), limit.windowSeconds());

        response.setHeader("X-RateLimit-Limit", String.valueOf(limit.maxRequests()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(usage.remaining()));
        response.setHeader("X-RateLimit-Reset", String.valueOf(usage.resetSeconds()));
        if (usage.allowed()) {
            return true;
        }
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(usage.resetSeconds()));
        objectMapper.writeValue(response.getOutputStream(), ErrorResponse.of("RATE_LIMIT_EXCEEDED",
                "Rate limit exceeded. Try again in " + usage.resetSeconds() + " seconds.", request.getRequestURI()));
        return false;
    }

    /** The most specific configured prefix wins. */
    static RateLimitConfig findMatchingConfig(String route, Map<String, RateLimitConfig> limits) {
        return limits.entrySet().stream()
                .filter(entry -> route.startsWith(entry.getKey()))
                .max(Comparator.comparingInt(entry -> entry.getKey().length()))
                .map(Map.Entry::getValue)
                .orElseGet(() -> limits.get("default"));
    }
}
