package ma.nobti.payment.infra;

import ma.nobti.payment.infra.gateway.StripeWebhookHandler;
import com.stripe.Stripe;
import ma.nobti.payment.application.service.PaymentApplicationService;
import ma.nobti.payment.domain.model.PaymentWebhookEvent;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class StripeWebhookHandlerTest {

    private final PaymentApplicationService payments = mock(PaymentApplicationService.class);

    @Test
    void passesOnWhatStripeReallyReceived() {
        var event = new PaymentWebhookEvent();
        event.setEventType("payment_intent.succeeded");
        event.setPayload("""
                {"id": "evt_1", "object": "event", "type": "payment_intent.succeeded", "api_version": "%s",
                 "data": {"object": {"id": "pi_1", "object": "payment_intent", "latest_charge": "ch_1",
                                     "amount": 30000, "amount_received": 20050, "currency": "mad"}}}
                """.formatted(Stripe.API_VERSION));

        new StripeWebhookHandler(payments).replay(event);

        verify(payments).handlePaymentSuccess("pi_1", "ch_1", new BigDecimal("200.50"), "mad");
    }
}
