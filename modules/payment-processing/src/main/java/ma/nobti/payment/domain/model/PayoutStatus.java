package ma.nobti.payment.domain.model;

public enum PayoutStatus {
    PENDING,
    PROCESSING,
    PAID,
    /** The transfer never happened, so it can be tried again. */
    FAILED,
    /** The provider was paid and the money was taken back. Must not be paid again. */
    REVERSED
}
