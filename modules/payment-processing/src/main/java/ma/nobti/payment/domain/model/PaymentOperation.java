package ma.nobti.payment.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * One money movement asked of the payment provider. It is stored before the provider is called, and
 * its id is the idempotency key, so a repeated call cannot move the money again.
 */
@Entity
@Table(name = "payment_operation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentOperation {

    public enum Type { TRANSFER, REVERSAL, REFUND }

    /** PENDING also covers "the provider did not answer": the money may or may not have moved. */
    public enum Status { PENDING, SUCCEEDED, FAILED }

    @Id
    @GeneratedValue
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(name = "payout_id")
    private UUID payoutId;

    /** Operation that must succeed first. */
    @Column(name = "depends_on")
    private UUID dependsOn;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    /** The charge (transfer), transfer (reversal) or payment intent (refund) the money comes from. */
    @Column(name = "source_ref", nullable = false, length = 100)
    private String sourceRef;

    /** The provider's account, for a transfer. */
    @Column(name = "destination_ref", length = 100)
    private String destinationRef;

    @Column(length = 500)
    private String reason;

    @Column(name = "result_ref", length = 100)
    private String resultRef;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "first_attempt_at")
    private Instant firstAttemptAt;

    @Column(name = "claimed_until")
    private Instant claimedUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    private PaymentOperation(Type type, UUID transactionId, BigDecimal amount, String currency, String sourceRef) {
        if (amount.signum() <= 0) {
            throw new IllegalArgumentException("Only a positive amount can be moved");
        }
        this.type = type;
        this.transactionId = transactionId;
        this.amount = amount;
        this.currency = currency;
        this.sourceRef = sourceRef;
    }

    /** Pays the provider, from the charge of the client (not the payment intent). */
    public static PaymentOperation transfer(Payout payout, String destinationAccount) {
        PaymentOperation operation = new PaymentOperation(Type.TRANSFER, payout.getTransactionId(),
                payout.getAmount(), payout.getCurrency(), payout.getSourceChargeId());
        operation.payoutId = payout.getId();
        operation.destinationRef = destinationAccount;
        return operation;
    }

    /** Takes money back from the provider. */
    public static PaymentOperation reversal(PaymentTransaction transaction, Money amount) {
        return new PaymentOperation(Type.REVERSAL, transaction.getId(), amount.amount(), amount.currency(),
                transaction.getStripeTransferId());
    }

    /** Gives money back to the client. */
    public static PaymentOperation refund(PaymentTransaction transaction, Money amount, String reason) {
        PaymentOperation operation = new PaymentOperation(Type.REFUND, transaction.getId(), amount.amount(),
                amount.currency(), transaction.getStripePaymentIntentId());
        operation.reason = reason;
        return operation;
    }

    /** This one waits until the other has succeeded. */
    public void startAfter(PaymentOperation other) {
        this.dependsOn = other.id;
    }

    public boolean isPending(Type expected) {
        return type == expected && status == Status.PENDING;
    }

    public Money money() {
        return new Money(amount, currency);
    }

    public void claim(Duration duration) {
        Instant now = Instant.now();
        attempts++;
        if (firstAttemptAt == null) {
            firstAttemptAt = now;
        }
        claimedUntil = now.plus(duration);
    }

    public void succeed(String result) {
        status = Status.SUCCEEDED;
        resultRef = result;
        lastError = null;
        claimedUntil = null;
        completedAt = Instant.now();
    }

    public void fail(String error) {
        status = Status.FAILED;
        completedAt = Instant.now();
        releaseAfter(error);
    }

    /** Lets the operation be tried again after an unclear outcome. */
    public void releaseAfter(String error) {
        lastError = error == null ? null : error.substring(0, Math.min(500, error.length()));
        claimedUntil = null;
    }
}
