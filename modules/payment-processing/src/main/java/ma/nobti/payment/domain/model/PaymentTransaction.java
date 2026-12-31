package ma.nobti.payment.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_transaction")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class PaymentTransaction {

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID providerId;

    private UUID serviceId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(precision = 10, scale = 2)
    private BigDecimal fee;

    @Column(precision = 10, scale = 2)
    private BigDecimal netAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "stripe_payment_intent_id", length = 100)
    private String stripePaymentIntentId;

    @Column(name = "stripe_charge_id", length = 100)
    private String stripeChargeId;

    @Column(name = "stripe_transfer_id", length = 100)
    private String stripeTransferId;

    @Column(length = 500)
    private String failureMessage;

    @Column(name = "refunded_amount", precision = 10, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Column(name = "refund_reason", length = 500)
    private String refundReason;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant completedAt;

    public PaymentTransaction(UUID userId, UUID providerId, UUID serviceId, String currency, BigDecimal amount) {
        this.userId = userId;
        this.providerId = providerId;
        this.serviceId = serviceId;
        this.currency = currency;
        this.amount = amount;
        this.status = PaymentStatus.PENDING;
        this.createdAt = Instant.now();
    }

    /** The payment was started at the payment company, under this id. */
    public void linkPaymentIntent(String stripePaymentIntentId) {
        this.stripePaymentIntentId = stripePaymentIntentId;
    }

    public Money price() {
        return new Money(amount, currency);
    }

    /** The client's money arrived, even if some or all of it was given back later. */
    public boolean isCaptured() {
        return status == PaymentStatus.SUCCEEDED
                || status == PaymentStatus.REFUNDED
                || status == PaymentStatus.PARTIALLY_REFUNDED;
    }

    /** Nobody gets goods, and no provider gets money, for a different sum than the price. */
    public void requireReceived(BigDecimal receivedAmount, String receivedCurrency) {
        if (receivedAmount == null || receivedAmount.compareTo(amount) != 0
                || !currency.equalsIgnoreCase(receivedCurrency)) {
            throw new IllegalStateException("Payment %s received %s %s, but %s %s was expected".formatted(
                    stripePaymentIntentId, receivedAmount, receivedCurrency, amount, currency));
        }
    }

    /** Also after a failure: a client whose card was refused can try another one for the same payment. */
    public void markSucceeded(String stripePaymentIntentId, String stripeChargeId, BigDecimal fee) {
        requireNotCaptured();
        this.status = PaymentStatus.SUCCEEDED;
        this.stripePaymentIntentId = stripePaymentIntentId;
        this.stripeChargeId = stripeChargeId;
        this.fee = fee;
        this.netAmount = amount.subtract(fee);
        this.completedAt = Instant.now();
    }

    public void markFailed(String failureMessage) {
        requireNotCaptured();
        this.status = PaymentStatus.FAILED;
        this.failureMessage = failureMessage;
        this.completedAt = Instant.now();
    }

    private void requireNotCaptured() {
        if (isCaptured()) {
            throw new IllegalStateException("This payment is already settled (" + status + ")");
        }
    }

    /**
     * Checks a refund before any money moves.
     *
     * @param requested null for everything that is left
     * @return the amount to give back
     */
    public Money checkRefund(BigDecimal requested) {
        if (status != PaymentStatus.SUCCEEDED && status != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new IllegalStateException("Only captured or partially refunded transactions can be refunded");
        }
        Money refundable = refundable();
        if (!refundable.isPositive()) {
            throw new IllegalStateException("This transaction has already been fully refunded");
        }
        Money refund = requested == null ? refundable : new Money(requested, currency);
        if (!refund.isPositive()) {
            throw new IllegalArgumentException("Refund amount must be positive");
        }
        if (refund.isMoreThan(refundable)) {
            throw new IllegalArgumentException(
                    "Refund amount exceeds the refundable balance (" + refundable.amount() + ")");
        }
        return refund;
    }

    /** Records a refund, possibly of a part, that the payment company has carried out. */
    public void applyRefund(BigDecimal refundAmount, String reason) {
        Money refund = checkRefund(refundAmount);
        this.refundedAmount = refunded().plus(refund).amount();
        if (reason != null && !reason.isBlank()) {
            this.refundReason = reason.trim();
        }
        this.status = refundable().isPositive() ? PaymentStatus.PARTIALLY_REFUNDED : PaymentStatus.REFUNDED;
        this.completedAt = Instant.now();
    }

    private Money refunded() {
        return new Money(refundedAmount == null ? BigDecimal.ZERO : refundedAmount, currency);
    }

    public Money refundable() {
        return price().minus(refunded());
    }

    /** What the provider got for everything that is given back, including the next refund. */
    public Money providerShareAfter(Money refund) {
        Money givenBack = refunded().plus(refund);
        Money wholeFee = new Money(fee == null ? BigDecimal.ZERO : fee, currency);
        return givenBack.minus(wholeFee.shareFor(givenBack, price()));
    }

    /** Records the Stripe transfer that paid the provider, so it can be reversed on refund. */
    public void markTransferred(String stripeTransferId) {
        this.stripeTransferId = stripeTransferId;
    }
}
