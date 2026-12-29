package ma.nobti.subscription.domain.model;

public enum SubscriptionTier {
    FREE(10),
    BASIC(Integer.MAX_VALUE),
    PREMIUM(Integer.MAX_VALUE),
    ENTERPRISE(Integer.MAX_VALUE);

    private final int maxServices;

    SubscriptionTier(int maxServices) {
        this.maxServices = maxServices;
    }

    /** How many services a business can offer; {@link Integer#MAX_VALUE} is no limit. */
    public int maxServices() {
        return maxServices;
    }
}
