package ma.noba.identity.domain.service;

public interface RateLimiterService {
    /** Consumes from the default limit. */
    boolean tryConsume(String key, long tokens);

    /** Consumes from a limit of {@code maxRequests} per window. */
    boolean tryConsume(String key, long tokens, long maxRequests);
}
