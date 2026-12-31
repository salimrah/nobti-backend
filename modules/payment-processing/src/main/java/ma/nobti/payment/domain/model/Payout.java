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

    public void markPaid() {
        this.status = PayoutStatus.PAID;
        this.paidAt = Instant.now();
    }

    public void markPaid(String stripeTransferId) {
        this.stripeTransferId = stripeTransferId;
        markPaid();
    }

    public void markReversed() {
        this.status = PayoutStatus.REVERSED;
    }

    public void markFailed() {
        this.status = PayoutStatus.FAILED;
    }

    public void markPending() {
        this.status = PayoutStatus.PENDING;
    }
}
