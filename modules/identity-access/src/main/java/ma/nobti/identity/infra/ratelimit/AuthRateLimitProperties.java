package ma.nobti.identity.infra.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Requests per minute that one IP address may send to each auth endpoint.
 *
 * <p>Mobile carriers put many phones behind one address, so these limits only slow down abuse. Guessing
 * against a single account is limited separately, per account and per challenge.
 *
 * @param perEndpoint limit for every endpoint without its own value
 * @param refresh     token refresh: high, because the apps end the session when a refresh fails
 * @param mfaVerify   second factor: low, because the codes are short; attempts are also limited per account
 */
@ConfigurationProperties(prefix = "auth.rate-limit")
public record AuthRateLimitProperties(
        @DefaultValue("20") long perEndpoint,
        @DefaultValue("120") long refresh,
        @DefaultValue("5") long mfaVerify) {
}
