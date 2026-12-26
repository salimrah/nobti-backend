package ma.noba.identity.domain.model;

/** What a signed token may be used for, stored in its {@link #CLAIM} claim. */
public enum SignedTokenType {
    /** Authenticates API requests. */
    ACCESS,
    /** Only proves the first login factor; accepted by the second login step and nowhere else. */
    MFA;

    public static final String CLAIM = "typ";

    public String value() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
