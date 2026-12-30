package ma.nobti.assist.domain;

import java.math.BigDecimal;

/**
 * @param price   in dirham, null when it cannot be read
 * @param minutes null when the list does not say it
 * @param sure    false when the owner should look twice
 */
public record SuggestedService(String name, BigDecimal price, Integer minutes, boolean sure) {}
