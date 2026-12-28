package ma.nobti.identity.domain.service;

public interface LoginAttemptLimiter {
    int DEFAULT_MAX_FAILURES = 5;

    default boolean isAllowed(String key) {
        return isAllowed(key, DEFAULT_MAX_FAILURES);
    }

    /** False once there were {@code maxFailures} failures in 15 minutes. */
    boolean isAllowed(String key, int maxFailures);

    void recordFailure(String key);
    void reset(String key);
}
