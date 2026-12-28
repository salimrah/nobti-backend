package ma.nobti.identity.domain.service;

public interface RateLimiterService {
    /** Consumes from the default limit. */
    boolean tryConsume(String key, long tokens);

    /** Consumes from a limit of {@code maxRequests} per window. */
    boolean tryConsume(String key, long tokens, long maxRequests);

    /** Counts one request against a limit of {@code maxRequests} per hour. */
    boolean tryConsumeHourly(String key, long maxRequests);
}
