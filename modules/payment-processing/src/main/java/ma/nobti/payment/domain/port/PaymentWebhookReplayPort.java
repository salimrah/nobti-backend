package ma.nobti.payment.domain.port;

import ma.nobti.payment.domain.model.PaymentWebhookEvent;

/** Re-applies a stored provider webhook, implemented by the provider adapter (Stripe today). */
public interface PaymentWebhookReplayPort {

    void replay(PaymentWebhookEvent event);
}
