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
@Table(name = "payout")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Payout {

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(nullable = false)
    private UUID providerId;

    /** Payment this payout comes from. */
    @Column(name = "transaction_id")
    private UUID transactionId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PayoutStatus status;

    @Column(name = "stripe_transfer_id", length = 100)
    private String stripeTransferId;

    /** Charge the transfer was funded from, needed to retry a failed payout. */
    @Column(name = "source_charge_id", length = 100)
    private String sourceChargeId;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant paidAt;

    /** The provider's share of a successful payment. */
    public static Payout of(PaymentTransaction transaction) {
        Payout payout = new Payout();
        payout.providerId = transaction.getProviderId();
        payout.transactionId = transaction.getId();
        payout.sourceChargeId = transaction.getStripeChargeId();
        payout.amount = transaction.getNetAmount();
        payout.currency = transaction.getCurrency();
        payout.status = PayoutStatus.PENDING;
        payout.createdAt = Instant.now();
        return payout;
    }

    public void markProcessing(String stripeTransferId) {
        this.status = PayoutStatus.PROCESSING;
        this.stripeTransferId = stripeTransferId;
    }

    /** The money is with the provider. */
    public void markPaid(String stripeTransferId) {
        requireOpen();
        this.stripeTransferId = stripeTransferId;
        settle();
    }

    /** Stripe reports the transfer. Its messages can come late or twice, so a settled payout stays as it is. */
    public void confirmTransfer() {
        if (!isSettled()) {
            settle();
        }
    }

    private void settle() {
        this.status = PayoutStatus.PAID;
        this.paidAt = Instant.now();
    }

    public void markReversed() {
        this.status = PayoutStatus.REVERSED;
    }

    public void markFailed() {
        requireOpen();
        this.status = PayoutStatus.FAILED;
    }

    /** Only a transfer that certainly did not happen can be repeated. */
    public void requireRetryable() {
        if (status != PayoutStatus.FAILED) {
            throw new IllegalStateException("Only failed payouts can be retried");
        }
        if (sourceChargeId == null) {
            throw new IllegalStateException("This payout has no source charge to retry from");
        }
    }

    public void retry() {
        requireRetryable();
        this.status = PayoutStatus.PENDING;
    }

    private boolean isSettled() {
        return status == PayoutStatus.PAID || status == PayoutStatus.REVERSED;
    }

    private void requireOpen() {
        if (isSettled()) {
            throw new IllegalStateException("This payout is already settled (" + status + ")");
        }
    }
}
