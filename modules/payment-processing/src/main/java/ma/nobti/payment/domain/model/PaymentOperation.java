package ma.nobti.payment.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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
@NoArgsConstructor
public class PaymentOperation {

    public enum Type { TRANSFER, REVERSAL, REFUND }

    /** PENDING also covers "the provider did not answer": the money may or may not have moved. */
    public enum Status { PENDING, SUCCEEDED, FAILED }

    @Id
    @GeneratedValue
    @Setter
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
    @Setter
    private UUID payoutId;

    /** Operation that must succeed first. */
    @Column(name = "depends_on")
    @Setter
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
    @Setter
    private String destinationRef;

    @Column(length = 500)
    @Setter
    private String reason;

    @Column(name = "result_ref", length = 100)
    private String resultRef;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "first_attempt_at")
    @Setter
    private Instant firstAttemptAt;

    @Column(name = "claimed_until")
    private Instant claimedUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    public PaymentOperation(Type type, UUID transactionId, BigDecimal amount, String currency, String sourceRef) {
        this.type = type;
        this.transactionId = transactionId;
        this.amount = amount;
        this.currency = currency;
        this.sourceRef = sourceRef;
    }

    public boolean isPending(Type expected) {
        return type == expected && status == Status.PENDING;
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
