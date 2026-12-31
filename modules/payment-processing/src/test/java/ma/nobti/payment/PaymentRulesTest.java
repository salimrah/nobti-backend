package ma.nobti.payment;

import ma.nobti.payment.domain.model.Money;
import ma.nobti.payment.domain.model.PaymentStatus;
import ma.nobti.payment.domain.model.PaymentTransaction;
import ma.nobti.payment.domain.model.Payout;
import ma.nobti.payment.domain.model.PayoutStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentRulesTest {

    private static Money mad(String amount) {
        return new Money(new BigDecimal(amount), "MAD");
    }

    private static PaymentTransaction pending() {
        return new PaymentTransaction(UUID.randomUUID(), UUID.randomUUID(), null, "MAD", new BigDecimal("100.00"));
    }

    private static PaymentTransaction paid() {
        PaymentTransaction payment = pending();
        payment.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        return payment;
    }

    @Test
    void moneyNeverMixesCurrenciesOrLosesParts() {
        assertThat(mad("10").plus(new Money(new BigDecimal("0.5"), "mad"))).isEqualTo(mad("10.50"));
        assertThat(mad("10.10").times(new BigDecimal("0.05"))).isEqualTo(mad("0.51"));
        assertThat(mad("5").shareFor(mad("33.33"), mad("100"))).isEqualTo(mad("1.67"));
        assertThatThrownBy(() -> mad("1").plus(new Money(BigDecimal.ONE, "EUR"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> mad("10.005")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRefundIsPositiveAndNeverMoreThanWhatIsLeft() {
        PaymentTransaction payment = paid();
        for (String wrong : new String[]{"0", "-1", "100.01", "10.005"}) {
            assertThatThrownBy(() -> payment.applyRefund(new BigDecimal(wrong), null))
                    .as(wrong).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);

        payment.applyRefund(new BigDecimal("60"), "late");
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        assertThat(payment.checkRefund(null)).isEqualTo(mad("40"));
        assertThatThrownBy(() -> payment.applyRefund(new BigDecimal("40.01"), null))
                .isInstanceOf(IllegalArgumentException.class);

        payment.applyRefund(new BigDecimal("40"), null);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThatThrownBy(() -> payment.applyRefund(BigDecimal.ONE, null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pending().checkRefund(null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theSharesOfSeveralRefundsAddUpToWhatTheProviderGot() {
        PaymentTransaction payment = paid();
        Money first = payment.providerShareAfter(mad("33.33"));
        payment.applyRefund(new BigDecimal("33.33"), null);

        assertThat(first).isEqualTo(mad("31.66"));
        assertThat(payment.providerShareAfter(payment.refundable())).isEqualTo(mad("95.00"));
    }

    @Test
    void aSettledPaymentStaysSettledButAFailedOneCanStillSucceed() {
        assertThatThrownBy(() -> paid().markFailed("late")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> paid().markSucceeded("pi_1", "ch_1", BigDecimal.ONE)).isInstanceOf(IllegalStateException.class);

        PaymentTransaction secondCard = pending();
        secondCard.markFailed("card_declined");
        secondCard.markSucceeded("pi_1", "ch_1", BigDecimal.ONE);
        assertThat(secondCard.isCaptured()).isTrue();
    }

    @Test
    void lateMessagesDoNotChangeASettledPayout() {
        Payout payout = Payout.of(paid());
        payout.markPaid("tr_1");
        var paidAt = payout.getPaidAt();
        payout.confirmTransfer();
        assertThat(payout.getPaidAt()).isEqualTo(paidAt);

        payout.markReversed();
        payout.confirmTransfer();
        assertThat(payout.getStatus()).isEqualTo(PayoutStatus.REVERSED);
        assertThatThrownBy(() -> payout.markPaid("tr_2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(payout::retry).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void onlyAFailedPayoutIsPaidAgain() {
        Payout payout = Payout.of(paid());
        assertThatThrownBy(payout::retry).isInstanceOf(IllegalStateException.class);

        payout.markFailed();
        payout.retry();
        payout.markPaid("tr_2");

        assertThat(payout.getStatus()).isEqualTo(PayoutStatus.PAID);
    }
}
