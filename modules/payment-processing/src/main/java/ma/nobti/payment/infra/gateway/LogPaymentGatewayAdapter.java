package ma.nobti.payment.infra.gateway;

import lombok.extern.slf4j.Slf4j;
import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.model.PaymentTransaction;
import ma.nobti.payment.domain.port.PaymentGatewayPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Dev/no-credentials adapter: selected when the gateway is "stripe" but no Stripe key is set.
 * It keeps checkout/payout flows working locally without calling a provider.
 */
@Slf4j
@Component
@ConditionalOnExpression("'${payment.gateway:stripe}' == 'stripe' && !T(org.springframework.util.StringUtils).hasText('${app.stripe.secret-key:}')")
public class LogPaymentGatewayAdapter implements PaymentGatewayPort {

    @Override
    public String createPaymentIntent(PaymentTransaction transaction, String customerEmail, String returnUrl) {
        log.warn("Payment gateway not configured — would create a payment intent for transaction {} amount {}",
            transaction.getId(), transaction.getAmount());
        transaction.setStripePaymentIntentId("pi_mock_" + transaction.getId());
        return "pi_mock_secret_" + transaction.getId();
    }

    @Override
    public String processRefund(String idempotencyKey, String gatewayPaymentIntentId, BigDecimal amount) {
        log.warn("Payment gateway not configured — would refund {} amount {}", gatewayPaymentIntentId, amount);
        return "re_mock_" + idempotencyKey;
    }

    @Override
    public String createAccountLink(UUID providerId, String returnUrl, String refreshUrl) {
        log.warn("Payment gateway not configured — would create an account link for provider {}", providerId);
        return refreshUrl;
    }

    @Override
    public String transferToProvider(String idempotencyKey, String sourceChargeId, String gatewayAccountId,
                                     BigDecimal amount, String currency) {
        log.warn("Payment gateway not configured — would transfer {} {} to {} from charge {}",
            amount, currency, gatewayAccountId, sourceChargeId);
        return "tr_mock_" + idempotencyKey;
    }

    @Override
    public String reverseProviderTransfer(String idempotencyKey, String gatewayTransferId, BigDecimal amount) {
        log.warn("Payment gateway not configured — would reverse transfer {} amount {}", gatewayTransferId, amount);
        return "trr_mock_" + idempotencyKey;
    }

    @Override
    public boolean accountPayoutsEnabled(String gatewayAccountId) {
        log.warn("Payment gateway not configured — treating account {} as payouts-enabled for local dev", gatewayAccountId);
        return true;
    }

    @Override
    public Optional<String> findResult(PaymentOperation operation) {
        return Optional.empty();
    }
}
