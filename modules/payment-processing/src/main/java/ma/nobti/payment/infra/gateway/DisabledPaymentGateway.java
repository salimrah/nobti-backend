package ma.nobti.payment.infra.gateway;

import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.model.PaymentTransaction;
import ma.nobti.payment.domain.port.PaymentGatewayPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/** Selected with {@code PAYMENT_GATEWAY=none}: every payment operation is refused. */
@Component
@ConditionalOnProperty(name = "payment.gateway", havingValue = "none")
public class DisabledPaymentGateway implements PaymentGatewayPort {

    @Override
    public String createPaymentIntent(PaymentTransaction transaction, String customerEmail, String returnUrl) {
        throw disabled();
    }

    @Override
    public String processRefund(String idempotencyKey, String gatewayPaymentIntentId, BigDecimal amount) {
        throw disabled();
    }

    @Override
    public String createAccountLink(UUID providerId, String returnUrl, String refreshUrl) {
        throw disabled();
    }

    @Override
    public boolean accountPayoutsEnabled(String gatewayAccountId) {
        return false;
    }

    @Override
    public String transferToProvider(String idempotencyKey, String sourceChargeId, String gatewayAccountId,
                                     BigDecimal amount, String currency) {
        throw disabled();
    }

    @Override
    public String reverseProviderTransfer(String idempotencyKey, String gatewayTransferId, BigDecimal amount) {
        throw disabled();
    }

    @Override
    public Optional<String> findResult(PaymentOperation operation) {
        throw disabled();
    }

    /** Not a refusal: an operation started before payments were switched off may have moved money. */
    private static IllegalStateException disabled() {
        return new IllegalStateException("Payments are disabled");
    }
}
