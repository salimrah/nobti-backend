package ma.nobti.payment.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** An amount together with its currency, so that two currencies are never mixed. Always has two decimals. */
public record Money(BigDecimal amount, String currency) {

    private static final int DECIMALS = 2;

    public Money {
        if (amount.stripTrailingZeros().scale() > DECIMALS) {
            throw new IllegalArgumentException("An amount can have at most two decimals: " + amount);
        }
        amount = amount.setScale(DECIMALS, RoundingMode.UNNECESSARY);
        currency = currency.toUpperCase(Locale.ROOT);
    }

    public Money plus(Money other) {
        return new Money(amount.add(sameCurrency(other).amount), currency);
    }

    public Money minus(Money other) {
        return new Money(amount.subtract(sameCurrency(other).amount), currency);
    }

    /** @param rate for example 0.05 for five percent */
    public Money times(BigDecimal rate) {
        return new Money(amount.multiply(rate).setScale(DECIMALS, RoundingMode.HALF_UP), currency);
    }

    /** The share of this amount that belongs to a part of the whole. */
    public Money shareFor(Money part, Money whole) {
        return new Money(amount.multiply(sameCurrency(part).amount)
                .divide(sameCurrency(whole).amount, DECIMALS, RoundingMode.HALF_UP), currency);
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    public boolean isMoreThan(Money other) {
        return amount.compareTo(sameCurrency(other).amount) > 0;
    }

    private Money sameCurrency(Money other) {
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException("Cannot mix " + currency + " and " + other.currency);
        }
        return other;
    }

    @Override
    public String toString() {
        return amount + " " + currency;
    }
}
