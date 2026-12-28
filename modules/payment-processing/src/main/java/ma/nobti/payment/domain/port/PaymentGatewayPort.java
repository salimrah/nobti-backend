package ma.nobti.payment.domain.port;

import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.model.PaymentTransaction;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Provider-neutral payment gateway contract.
 *
 * <p>Implemented by the Stripe adapter today; a local PSP, cash/bank-transfer flow, or any
 * other provider can be dropped in behind this port without touching the payment domain or the
 * checkout/payout use cases.
 *
 * <p>Methods that move money take an idempotency key: repeating a call with the same key must not move
 * the money again. They throw {@link PaymentRejectedException} when it is certain that nothing moved;
 * after any other exception the outcome is unknown.
 */
public interface PaymentGatewayPort {

    /** Creates a payment intent and returns the client secret/token for the client. */
    String createPaymentIntent(PaymentTransaction transaction, String customerEmail, String returnUrl);

    /** Refunds (part of) a captured payment; returns the refund id. */
    String processRefund(String idempotencyKey, String gatewayPaymentIntentId, BigDecimal amount);

    /** Creates the provider onboarding link for payouts. */
    String createAccountLink(UUID providerId, String returnUrl, String refreshUrl);

    /** @return true only if the provider account is able to receive payouts. */
    boolean accountPayoutsEnabled(String gatewayAccountId);

    /** Transfers the net amount to the provider's account; returns the transfer id. */
    String transferToProvider(String idempotencyKey, String sourceChargeId, String gatewayAccountId, BigDecimal amount,
                              String currency);

    /** Reverses (part of) a previously created transfer; returns the reversal id. */
    String reverseProviderTransfer(String idempotencyKey, String gatewayTransferId, BigDecimal amount);

    /** Looks up whether an earlier attempt of this operation went through; returns its result id. */
    Optional<String> findResult(PaymentOperation operation);
}
