package ma.nobti.packagegift.domain.port;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Gift-card module's view of a payment. Keeps gift-card issuance free of the payment module's
 * entities, so checkout/payment can be replaced without touching the gift-card domain.
 */
public interface GiftCardPaymentPort {

    Optional<VerifiedPayment> findVerifiedPayment(UUID paymentTransactionId);

    /** @param serviceId the service this payment bought, or null for a payment without a service */
    record VerifiedPayment(UUID id, UUID userId, UUID providerId, UUID serviceId, BigDecimal amount,
                           String currency, boolean succeeded) {
    }
}
