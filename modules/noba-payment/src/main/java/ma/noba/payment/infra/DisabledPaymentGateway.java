package ma.noba.payment.infra;

import ma.noba.payment.domain.model.PaymentTransaction;
import ma.noba.payment.domain.port.PaymentGatewayPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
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
    public void processRefund(String gatewayPaymentIntentId, BigDecimal amount) {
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
    public String transferToProvider(String sourceChargeId, String gatewayAccountId, BigDecimal amount, String currency) {
        throw disabled();
    }

    @Override
    public void reverseProviderTransfer(String gatewayTransferId, BigDecimal amount) {
        throw disabled();
    }

    private static IllegalStateException disabled() {
        return new IllegalStateException("Payments are disabled");
    }
}
