package ma.nobti.payment;

import ma.nobti.shared.domain.Brand;
import ma.nobti.payment.application.dto.CreateCheckoutRequest;
import ma.nobti.payment.application.service.PaymentApplicationService;
import ma.nobti.payment.domain.model.PaymentStatus;
import ma.nobti.payment.domain.model.PaymentTransaction;
import ma.nobti.payment.domain.model.Payout;
import ma.nobti.payment.domain.model.PayoutStatus;
import ma.nobti.payment.domain.model.ProviderPayoutSettings;
import ma.nobti.payment.domain.port.PaymentTransactionRepository;
import ma.nobti.payment.domain.port.PayoutRepository;
import ma.nobti.payment.domain.port.ProviderPayoutSettingsRepository;
import ma.nobti.payment.domain.port.ProviderServicePricePort;
import ma.nobti.payment.domain.port.PaymentGatewayPort;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ma.nobti.payment.application.service.PaymentOperationExecutor;
import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.port.PaymentOperationRepository;
import ma.nobti.payment.domain.port.PaymentRejectedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import ma.nobti.payment.infra.gateway.DisabledPaymentGateway;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentApplicationServiceTest {

    @Mock PaymentTransactionRepository transactionRepository;
    @Mock PayoutRepository payoutRepository;
    @Mock ProviderPayoutSettingsRepository payoutSettingsRepository;
    @Mock PaymentGatewayPort paymentGateway;
    @Mock ProviderServicePricePort providerServicePricePort;

    @Mock PaymentOperationRepository operationRepository;
    @Mock PlatformTransactionManager transactionManager;

    private final Map<UUID, PaymentOperation> operations = new LinkedHashMap<>();
    private PaymentApplicationService service;

    @BeforeEach
    void setUp() {
        TransactionTemplate dbTransaction = new TransactionTemplate(transactionManager);
        service = new PaymentApplicationService(transactionRepository, payoutRepository, payoutSettingsRepository,
                paymentGateway, providerServicePricePort, operationRepository,
                new PaymentOperationExecutor(operationRepository, transactionRepository, payoutRepository,
                        paymentGateway, dbTransaction), dbTransaction, new Brand("TestName", "example.com"));
        lenient().when(operationRepository.save(any())).thenAnswer(invocation -> {
            PaymentOperation operation = invocation.getArgument(0);
            if (operation.getId() == null) ReflectionTestUtils.setField(operation, "id", UUID.randomUUID());
            operations.put(operation.getId(), operation);
            return operation;
        });
        lenient().when(operationRepository.findById(any()))
                .thenAnswer(invocation -> Optional.ofNullable(operations.get(invocation.<UUID>getArgument(0))));
        lenient().when(operationRepository.findByTransactionId(any()))
                .thenAnswer(invocation -> List.copyOf(operations.values()));
        lenient().when(operationRepository.findByDependsOn(any())).thenAnswer(invocation -> operations.values().stream()
                .filter(operation -> invocation.getArgument(0).equals(operation.getDependsOn())).toList());
    }

    private void stubCheckoutPersistence() {
        when(transactionRepository.save(any())).thenAnswer(invocation -> {
            PaymentTransaction tx = invocation.getArgument(0);
            if (tx.getId() == null) ReflectionTestUtils.setField(tx, "id", UUID.randomUUID());
            return tx;
        });
        when(paymentGateway.createPaymentIntent(any(), any(), any())).thenReturn("secret");
    }

    private PaymentTransaction captureSavedTransaction() {
        ArgumentCaptor<PaymentTransaction> captor = ArgumentCaptor.forClass(PaymentTransaction.class);
        verify(transactionRepository, atLeastOnce()).save(captor.capture());
        return captor.getValue();
    }

    private PaymentTransaction pendingTransaction() {
        PaymentTransaction tx = new PaymentTransaction(
                UUID.randomUUID(), UUID.randomUUID(), null, "USD", new BigDecimal("100.00"));
        ReflectionTestUtils.setField(tx, "id", UUID.randomUUID());
        return tx;
    }

    @Test
    @DisplayName("A replayed success event for an already-succeeded transaction is ignored")
    void alreadySucceededReplayIsIgnored() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        when(transactionRepository.findByStripePaymentIntentIdForUpdate("pi_1")).thenReturn(Optional.of(tx));

        service.handlePaymentSuccess("pi_1", "ch_1", new BigDecimal("100.00"), "usd");

        verify(transactionRepository, never()).save(any());
        verify(paymentGateway, never()).transferToProvider(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("A success event replayed after a refund does not trigger a second transfer")
    void refundedTransactionReplayIsIgnored() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        tx.applyRefund(new BigDecimal("100.00"), null);
        when(transactionRepository.findByStripePaymentIntentIdForUpdate("pi_1")).thenReturn(Optional.of(tx));

        service.handlePaymentSuccess("pi_1", "ch_2", new BigDecimal("100.00"), "usd");

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(transactionRepository, never()).save(any());
        verify(paymentGateway, never()).transferToProvider(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("A pending transaction is settled once and the net amount is transferred")
    void pendingTransactionIsSettledAndTransferred() {
        PaymentTransaction tx = pendingTransaction();
        ProviderPayoutSettings settings = new ProviderPayoutSettings(tx.getProviderId());
        settings.updateStripeAccount("acct_1", true);
        when(transactionRepository.findByStripePaymentIntentIdForUpdate("pi_1")).thenReturn(Optional.of(tx));
        when(payoutSettingsRepository.findByProviderId(tx.getProviderId())).thenReturn(Optional.of(settings));
        when(transactionRepository.save(any())).thenReturn(tx);
        when(transactionRepository.findByIdForUpdate(tx.getId())).thenReturn(Optional.of(tx));
        when(payoutRepository.save(any())).thenAnswer(invocation -> {
            Payout payout = invocation.getArgument(0);
            ReflectionTestUtils.setField(payout, "id", UUID.randomUUID());
            when(payoutRepository.findByIdForUpdate(payout.getId())).thenReturn(Optional.of(payout));
            return payout;
        }).thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentGateway.transferToProvider(anyString(), eq("ch_1"), eq("acct_1"),
                eq(new BigDecimal("95.00")), eq("USD")))
                .thenReturn("tr_1");

        service.handlePaymentSuccess("pi_1", "ch_1", new BigDecimal("100.00"), "usd");

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(tx.getFee()).isEqualByComparingTo("5.00");
        assertThat(tx.getNetAmount()).isEqualByComparingTo("95.00");
        // Transfer uses the charge id + transaction currency (not the PaymentIntent id / hardcoded usd).
        verify(paymentGateway).transferToProvider(anyString(), eq("ch_1"), eq("acct_1"),
                eq(new BigDecimal("95.00")), eq("USD"));
        assertThat(tx.getStripeTransferId()).isEqualTo("tr_1");

        ArgumentCaptor<Payout> payoutCaptor = ArgumentCaptor.forClass(Payout.class);
        verify(payoutRepository, atLeastOnce()).save(payoutCaptor.capture());
        assertThat(payoutCaptor.getValue().getStripeTransferId()).isEqualTo("tr_1");
        assertThat(payoutCaptor.getValue().getStatus()).isEqualTo(PayoutStatus.PAID);
    }

    @Test
    @DisplayName("A payment failure marks the transaction FAILED with the reason")
    void paymentFailureMarksTransactionFailed() {
        PaymentTransaction tx = pendingTransaction();
        when(transactionRepository.findByStripePaymentIntentIdForUpdate("pi_1")).thenReturn(Optional.of(tx));
        when(transactionRepository.save(any())).thenReturn(tx);

        service.handlePaymentFailure("pi_1", "card_declined");

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(tx.getFailureMessage()).isEqualTo("card_declined");
    }

    @Test
    @DisplayName("Refund without a recorded transfer does not attempt a transfer reversal")
    void refundWithoutRecordedTransferDoesNotReverse() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        UUID id = tx.getId();
        when(transactionRepository.findByIdForUpdate(id)).thenReturn(Optional.of(tx));
        when(transactionRepository.save(any())).thenReturn(tx);

        service.processRefund(id);

        verify(paymentGateway, never()).reverseProviderTransfer(any(), any(), any());
        verify(paymentGateway).processRefund(anyString(), eq("pi_1"), eq(new BigDecimal("100.00")));
    }

    @Test
    @DisplayName("Refund reverses the provider transfer and marks the transaction refunded")
    void refundReversesTransferAndMarksRefunded() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        tx.markTransferred("tr_1");
        UUID id = tx.getId();
        when(transactionRepository.findByIdForUpdate(id)).thenReturn(Optional.of(tx));
        when(transactionRepository.save(any())).thenReturn(tx);

        service.processRefund(id);

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(paymentGateway).reverseProviderTransfer(anyString(), eq("tr_1"), eq(new BigDecimal("95.00")));
        verify(paymentGateway).processRefund(anyString(), eq("pi_1"), eq(new BigDecimal("100.00")));
    }

    @Test
    @DisplayName("Refund is rejected for a transaction that is not SUCCEEDED")
    void refundRejectsNonSucceeded() {
        PaymentTransaction tx = pendingTransaction();
        UUID id = tx.getId();
        when(transactionRepository.findByIdForUpdate(id)).thenReturn(Optional.of(tx));

        assertThatThrownBy(() -> service.processRefund(id)).isInstanceOf(IllegalStateException.class);

        verify(paymentGateway, never()).processRefund(any(), any(), any());
    }

    @Test
    @DisplayName("A transaction cannot be refunded twice")
    void refundCannotBeAppliedTwice() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        UUID id = tx.getId();
        when(transactionRepository.findByIdForUpdate(id)).thenReturn(Optional.of(tx));
        when(transactionRepository.save(any())).thenReturn(tx);

        service.processRefund(id);

        assertThatThrownBy(() -> service.processRefund(id)).isInstanceOf(IllegalStateException.class);
        verify(paymentGateway).processRefund(anyString(), eq("pi_1"), eq(new BigDecimal("100.00")));
    }

    @Test
    @DisplayName("A partial refund records the balance, reason and proportional transfer reversal")
    void partialRefund() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        tx.markTransferred("tr_1");
        UUID id = tx.getId();
        when(transactionRepository.findByIdForUpdate(id)).thenReturn(Optional.of(tx));
        when(transactionRepository.save(any())).thenReturn(tx);

        service.processRefund(id, new BigDecimal("40.00"), "damaged item");

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        assertThat(tx.getRefundedAmount()).isEqualByComparingTo("40.00");
        assertThat(tx.getRefundReason()).isEqualTo("damaged item");
        assertThat(tx.refundable().amount()).isEqualByComparingTo("60.00");
        verify(paymentGateway).processRefund(anyString(), eq("pi_1"), eq(new BigDecimal("40.00")));
        // 40 - (5 fee * 40/100) = 38 returned from the provider's share
        verify(paymentGateway).reverseProviderTransfer(anyString(), eq("tr_1"), eq(new BigDecimal("38.00")));
    }

    @Test
    @DisplayName("A refund cannot exceed the refundable balance")
    void refundAboveBalanceIsRejected() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        UUID id = tx.getId();
        when(transactionRepository.findByIdForUpdate(id)).thenReturn(Optional.of(tx));

        assertThatThrownBy(() -> service.processRefund(id, new BigDecimal("120.00"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exceeds");

        verify(paymentGateway, never()).processRefund(any(), any(), any());
    }

    @Test
    @DisplayName("Transfer events settle or reverse the matching payout")
    void transferEventsUpdatePayouts() {
        UUID providerId = UUID.randomUUID();
        Payout paid = payout("95.00");
        paid.markProcessing("tr_9");
        when(payoutRepository.findByStripeTransferId("tr_9")).thenReturn(Optional.of(paid));
        when(payoutRepository.save(any())).thenReturn(paid);

        assertThat(service.handleTransferEvent("tr_9", false)).isTrue();
        assertThat(paid.getStatus()).isEqualTo(PayoutStatus.PAID);
        assertThat(paid.getPaidAt()).isNotNull();

        Payout failed = payout("20.00");
        failed.markProcessing("tr_10");
        when(payoutRepository.findByStripeTransferId("tr_10")).thenReturn(Optional.of(failed));
        when(payoutRepository.save(any())).thenReturn(failed);

        assertThat(service.handleTransferEvent("tr_10", true)).isTrue();
        assertThat(failed.getStatus()).isEqualTo(PayoutStatus.REVERSED);
        // A late event must not turn it back into a paid payout.
        assertThat(service.handleTransferEvent("tr_10", false)).isTrue();
        assertThat(failed.getStatus()).isEqualTo(PayoutStatus.REVERSED);
        assertThat(service.handleTransferEvent("tr_missing", false)).isFalse();
    }

    @Test
    @DisplayName("Connected account updates keep the payout flag in sync")
    void accountUpdatedSyncsPayoutsEnabled() {
        UUID providerId = UUID.randomUUID();
        ProviderPayoutSettings settings = new ProviderPayoutSettings(providerId);
        settings.updateStripeAccount("acct_1", false);
        when(payoutSettingsRepository.findByStripeAccountId("acct_1")).thenReturn(Optional.of(settings));
        when(payoutSettingsRepository.save(any())).thenReturn(settings);

        assertThat(service.handleAccountUpdated("acct_1", true)).isTrue();
        assertThat(settings.isPayoutsEnabled()).isTrue();
        assertThat(service.handleAccountUpdated("acct_unknown", true)).isFalse();
    }

    @Test
    @DisplayName("A late failure event does not downgrade a succeeded transaction")
    void failureDoesNotDowngradeSucceeded() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        when(transactionRepository.findByStripePaymentIntentIdForUpdate("pi_1")).thenReturn(Optional.of(tx));

        service.handlePaymentFailure("pi_1", "declined");

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("Linking a Stripe account does not enable payouts unless Stripe confirms it")
    void updateStripeAccountRequiresVerification() {
        UUID providerId = UUID.randomUUID();
        ProviderPayoutSettings settings = new ProviderPayoutSettings(providerId);
        when(payoutSettingsRepository.findByProviderId(providerId)).thenReturn(Optional.of(settings));
        when(paymentGateway.accountPayoutsEnabled("acct_unverified")).thenReturn(false);
        when(payoutSettingsRepository.save(any())).thenReturn(settings);

        service.updateStripeAccount(providerId, "acct_unverified");

        assertThat(settings.isPayoutsEnabled()).isFalse();
        assertThat(settings.getStripeAccountId()).isEqualTo("acct_unverified");
    }

    @Test
    @DisplayName("Checkout derives the amount from the service price, ignoring the client amount")
    void checkoutUsesAuthoritativeServicePrice() {
        UUID providerId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        CreateCheckoutRequest request = new CreateCheckoutRequest(
                providerId.toString(), serviceId.toString(), new BigDecimal("1.00"), null);
        stubCheckoutPersistence();
        when(providerServicePricePort.findActiveServicePrice(providerId, serviceId))
                .thenReturn(Optional.of(new BigDecimal("500.00")));

        service.createCheckout(UUID.randomUUID(), request);

        PaymentTransaction saved = captureSavedTransaction();
        assertThat(saved.getAmount()).isEqualByComparingTo("500.00");
        assertThat(saved.getCurrency()).isEqualTo("MAD");
    }

    @Test
    @DisplayName("Checkout without a service keeps the client-supplied amount (e.g. gift cards)")
    void checkoutWithoutServiceUsesClientAmount() {
        UUID providerId = UUID.randomUUID();
        CreateCheckoutRequest request = new CreateCheckoutRequest(
                providerId.toString(), null, new BigDecimal("100.00"), null);
        stubCheckoutPersistence();

        service.createCheckout(UUID.randomUUID(), request);

        assertThat(captureSavedTransaction().getAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("Checkout for an unknown/unowned service is rejected")
    void checkoutRejectsUnknownService() {
        UUID providerId = UUID.randomUUID();
        UUID serviceId = UUID.randomUUID();
        CreateCheckoutRequest request = new CreateCheckoutRequest(
                providerId.toString(), serviceId.toString(), new BigDecimal("1.00"), null);
        when(providerServicePricePort.findActiveServicePrice(providerId, serviceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createCheckout(UUID.randomUUID(), request))
                .isInstanceOf(NotFoundException.class);

        verify(transactionRepository, never()).save(any());
    }

    @Test
    @DisplayName("A payment of another amount or currency is not accepted")
    void successWithAnotherSumIsRejected() {
        PaymentTransaction tx = new PaymentTransaction(
                UUID.randomUUID(), UUID.randomUUID(), null, "MAD", new BigDecimal("200.00"));
        when(transactionRepository.findByStripePaymentIntentIdForUpdate("pi_1")).thenReturn(Optional.of(tx));

        assertThatThrownBy(() -> service.handlePaymentSuccess("pi_1", "ch_1", new BigDecimal("2.00"), "mad"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.handlePaymentSuccess("pi_1", "ch_1", new BigDecimal("200.00"), "idr"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.handlePaymentSuccess("pi_1", "ch_1", null, null))
                .isInstanceOf(IllegalStateException.class);

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentGateway, never()).transferToProvider(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("After a refused refund, the provider's share is not taken back again")
    void refusedRefundDoesNotReverseTwice() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        tx.markTransferred("tr_1");
        when(transactionRepository.findByIdForUpdate(tx.getId())).thenReturn(Optional.of(tx));
        when(paymentGateway.processRefund(any(), any(), any()))
                .thenThrow(new PaymentRejectedException("no balance")).thenReturn("re_1");

        assertThatThrownBy(() -> service.processRefund(tx.getId())).isInstanceOf(PaymentRejectedException.class);
        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        service.processRefund(tx.getId());

        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(paymentGateway).reverseProviderTransfer(any(), any(), any());
        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(paymentGateway, times(2)).processRefund(keys.capture(), any(), any());
        // A refusal is final for its key, so a new attempt needs a new one.
        assertThat(keys.getAllValues()).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("If the provider's share cannot be taken back, the client is not refunded")
    void refusedReversalStopsTheRefund() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        tx.markTransferred("tr_1");
        when(transactionRepository.findByIdForUpdate(tx.getId())).thenReturn(Optional.of(tx));
        when(paymentGateway.reverseProviderTransfer(any(), any(), any()))
                .thenThrow(new PaymentRejectedException("insufficient balance"));

        assertThatThrownBy(() -> service.processRefund(tx.getId())).isInstanceOf(PaymentRejectedException.class);

        verify(paymentGateway, never()).processRefund(any(), any(), any());
        assertThat(operations.values()).hasSize(2)
                .allMatch(operation -> operation.getStatus() == PaymentOperation.Status.FAILED);
    }

    @Test
    @DisplayName("Switching payments off does not decide the outcome of an open operation")
    void disabledGatewayLeavesTheOperationOpen() {
        PaymentTransaction tx = pendingTransaction();
        tx.markSucceeded("pi_1", "ch_1", new BigDecimal("5.00"));
        when(transactionRepository.findByIdForUpdate(tx.getId())).thenReturn(Optional.of(tx));
        PaymentOperation refund = operationRepository.save(PaymentOperation.refund(tx, tx.price(), null));
        var executor = new PaymentOperationExecutor(operationRepository, transactionRepository, payoutRepository,
                new DisabledPaymentGateway(), new TransactionTemplate(transactionManager));

        for (Instant firstAttempt : new Instant[]{Instant.now(), Instant.now().minus(Duration.ofDays(2))}) {
            ReflectionTestUtils.setField(refund, "firstAttemptAt", firstAttempt);
            assertThatThrownBy(() -> executor.execute(refund.getId())).isInstanceOf(IllegalStateException.class);
            assertThat(refund.getStatus()).isEqualTo(PaymentOperation.Status.PENDING);
        }
    }

    /** Without a fee, so the amount is what the provider gets. */
    private static Payout payout(String amount) {
        PaymentTransaction transaction = new PaymentTransaction(
                UUID.randomUUID(), UUID.randomUUID(), null, "MAD", new BigDecimal(amount));
        transaction.markSucceeded("pi_payout", "ch_payout", BigDecimal.ZERO);
        return Payout.of(transaction);
    }
}
