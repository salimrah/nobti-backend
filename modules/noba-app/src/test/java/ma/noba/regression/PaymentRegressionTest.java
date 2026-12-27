package ma.noba.regression;

import ma.noba.admin.application.service.AdminService;
import ma.noba.packagegift.application.service.GiftCardApplicationService;
import ma.noba.payment.application.service.PaymentApplicationService;
import ma.noba.payment.application.service.PaymentWebhookLogService;
import ma.noba.payment.domain.model.PaymentTransaction;
import ma.noba.payment.domain.model.PaymentWebhookEvent;
import ma.noba.payment.domain.model.Payout;
import ma.noba.payment.domain.model.PayoutStatus;
import ma.noba.payment.domain.port.PaymentGatewayPort;
import ma.noba.payment.domain.port.PaymentTransactionRepository;
import ma.noba.payment.domain.port.PaymentWebhookEventRepository;
import ma.noba.payment.domain.port.PaymentWebhookReplayPort;
import ma.noba.payment.domain.port.PayoutRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Money must move exactly once, whatever fails or is delivered twice. Uses a recording fake gateway. */
class PaymentRegressionTest extends RegressionTestSupport {

    static final List<String> CALLS = new CopyOnWriteArrayList<>();
    static final BigDecimal PRICE = new BigDecimal("200.00");
    static volatile boolean refundFails;

    @TestConfiguration
    static class FakeGateway {

        @Bean
        @Primary
        PaymentGatewayPort recordingGateway() {
            return new PaymentGatewayPort() {
                @Override
                public String createPaymentIntent(PaymentTransaction transaction, String email, String returnUrl) {
                    transaction.setStripePaymentIntentId("pi_" + UUID.randomUUID());
                    return "secret";
                }

                @Override
                public void processRefund(String paymentIntentId, BigDecimal amount) {
                    if (refundFails) {
                        throw new IllegalStateException("gateway unavailable");
                    }
                    CALLS.add("refund");
                }

                @Override
                public String createAccountLink(UUID providerId, String returnUrl, String refreshUrl) {
                    CALLS.add("createAccount");
                    return "https://example.com/onboarding";
                }

                @Override
                public boolean accountPayoutsEnabled(String accountId) {
                    return true;
                }

                @Override
                public String transferToProvider(String chargeId, String accountId, BigDecimal amount, String currency) {
                    CALLS.add("transfer");
                    return "tr_" + UUID.randomUUID();
                }

                @Override
                public void reverseProviderTransfer(String transferId, BigDecimal amount) {
                    CALLS.add("reverse");
                }
            };
        }

        @Bean
        @Primary
        PaymentWebhookReplayPort failingReplay(@Lazy PaymentApplicationService payments) {
            return event -> payments.handlePaymentSuccess("pi_unknown", "ch_unknown", PRICE, "mad");
        }
    }

    @Autowired PaymentApplicationService payments;
    @Autowired PaymentTransactionRepository transactions;
    @Autowired PayoutRepository payouts;
    @Autowired PaymentWebhookLogService webhookLog;
    @Autowired PaymentWebhookEventRepository webhookEvents;
    @Autowired TransactionTemplate transactionTemplate;
    @Autowired GiftCardApplicationService giftCards;
    @Autowired AdminService adminService;

    private TestProvider provider;
    private TestUser client;

    @BeforeEach
    void setUp() {
        provider = newProvider();
        client = newUser();
        payments.getOrCreatePayoutSettings(provider.id());
        payments.updateStripeAccount(provider.id(), "acct_test");
        refundFails = false;
        CALLS.clear();
    }

    private PaymentTransaction pendingPayment() {
        var transaction = new PaymentTransaction(client.id(), provider.id(), null, "MAD", PRICE);
        transaction.setStripePaymentIntentId("pi_" + UUID.randomUUID());
        return transactions.save(transaction);
    }

    private PaymentTransaction paidPayment() {
        PaymentTransaction transaction = pendingPayment();
        payments.handlePaymentSuccess(transaction.getStripePaymentIntentId(), "ch_1", PRICE, "mad");
        assertThat(CALLS).containsExactly("transfer");
        CALLS.clear();
        return transaction;
    }

    @Test
    void clientCannotChooseTheCurrency() {
        UUID service = newService(provider, 200);

        created(call("POST", "/api/v1/payments/checkout", client.token(), Map.of(
                "providerId", provider.id().toString(), "serviceId", service.toString(),
                "currency", "idr", "amount", 3)));

        assertThat(count("select count(*) from payment_transaction where user_id = ? and currency = 'MAD' and amount = 200",
                client.id())).isOne();
    }

    @Test
    void aServicePaymentCannotAlsoBuyAGiftCard() {
        PaymentTransaction forService = new PaymentTransaction(
                client.id(), provider.id(), newService(provider, 200), "MAD", PRICE);
        forService.setStripePaymentIntentId("pi_" + UUID.randomUUID());
        forService = transactions.save(forService);
        payments.handlePaymentSuccess(forService.getStripePaymentIntentId(), "ch_1", PRICE, "mad");

        assertThat(buyGiftCard(forService).status()).isEqualTo(400);
        assertThat(created(buyGiftCard(paidPaymentWithoutService())).text("currency")).isEqualTo("MAD");
    }

    private PaymentTransaction paidPaymentWithoutService() {
        CALLS.clear();
        return paidPayment();
    }

    private Response buyGiftCard(PaymentTransaction payment) {
        return call("POST", "/api/v1/gift-cards/purchase", client.token(), Map.of(
                "providerId", provider.id().toString(), "amount", 200,
                "paymentTransactionId", payment.getId().toString()));
    }

    @Test
    @Disabled("Enabled in PR 1.12 — P0-10")
    void redeliveredSuccessWebhookTransfersOnce() {
        String intent = pendingPayment().getStripePaymentIntentId();
        transactionTemplate.executeWithoutResult(status -> {
            payments.handlePaymentSuccess(intent, "ch_1", PRICE, "mad");
            status.setRollbackOnly(); // the commit fails after the gateway was called
        });

        payments.handlePaymentSuccess(intent, "ch_1", PRICE, "mad");

        assertThat(CALLS).containsExactly("transfer");
    }

    @Test
    @Disabled("Enabled in PR 1.12 — P0-10")
    void retriedRefundReversesTheTransferOnce() {
        PaymentTransaction transaction = paidPayment();
        refundFails = true;
        assertThat(catchThrowable(() -> payments.processRefund(transaction.getId()))).isNotNull();
        refundFails = false;

        payments.processRefund(transaction.getId());

        assertThat(CALLS).containsOnlyOnce("reverse").containsOnlyOnce("refund");
    }

    @Test
    @Disabled("Enabled in PR 1.12 — P0-10")
    void reversedPayoutCannotBePaidAgain() {
        paidPayment();
        Payout payout = payouts.findByProviderIdAndStatus(provider.id(), PayoutStatus.PAID).get(0);
        payments.handleTransferEvent(payout.getStripeTransferId(), true);

        catchThrowable(() -> payments.retryPayout(payout.getId()));

        assertThat(CALLS).doesNotContain("transfer");
    }

    @Test
    @Disabled("Enabled in PR 2.8 — P1-14")
    void failedWebhookIsRecordedAsFailed() {
        var event = new PaymentWebhookEvent();
        event.setProvider("stripe");
        event.setEventId("evt_" + UUID.randomUUID());
        event.setEventType("payment_intent.succeeded");
        event.setPayload("{}");
        event.setStatus("RECEIVED");
        UUID id = webhookEvents.save(event).getId();

        catchThrowable(() -> webhookLog.process(id));

        assertThat(jdbc.queryForObject("select status from payment_webhook_event where id = ?", String.class, id))
                .isEqualTo("FAILED");
    }

    @Test
    @Disabled("Enabled in PR 2.8 — P1-14")
    void readingPayoutSettingsCreatesOneGatewayAccount() {
        UUID other = newProvider().id();

        payments.getOrCreatePayoutSettings(other);
        payments.getOrCreatePayoutSettings(other);

        assertThat(CALLS).containsExactly("createAccount");
    }

    @Test
    @Disabled("Enabled in PR 2.8 — P1-15")
    void giftCardIsRedeemedOnce() {
        String code = "G" + UUID.randomUUID().toString().substring(0, 12);
        jdbc.update("insert into gift_card(provider_id, buyer_id, amount, code) values (?, ?, 100, ?)",
                provider.id(), client.id(), code);

        var results = inParallel(8, i -> {
            UUID redeemer = client.id();
            return catchThrowable(() -> giftCards.redeemGiftCard(redeemer, code)) == null;
        });

        assertThat(results).containsOnlyOnce(true);
    }

    @Test
    @Disabled("Enabled in PR 2.10 — P1-17")
    void transactionExportIsComplete() {
        for (int i = 0; i < 101; i++) {
            pendingPayment();
        }

        String csv = adminService.exportTransactions(null);

        assertThat(csv.lines().filter(line -> line.contains(client.id().toString()))).hasSize(101);
    }
}
