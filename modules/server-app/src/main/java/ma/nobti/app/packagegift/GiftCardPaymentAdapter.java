package ma.nobti.app.packagegift;

import lombok.RequiredArgsConstructor;
import ma.nobti.packagegift.domain.port.GiftCardPaymentPort;
import ma.nobti.payment.domain.model.PaymentStatus;
import ma.nobti.payment.domain.port.PaymentTransactionRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class GiftCardPaymentAdapter implements GiftCardPaymentPort {

    private final PaymentTransactionRepository payments;

    @Override
    public Optional<VerifiedPayment> findVerifiedPayment(UUID paymentTransactionId) {
        return payments.findById(paymentTransactionId)
                .map(tx -> new VerifiedPayment(
                        tx.getId(),
                        tx.getUserId(),
                        tx.getProviderId(),
                        tx.getServiceId(),
                        tx.getAmount(),
                        tx.getCurrency(),
                        tx.getStatus() == PaymentStatus.SUCCEEDED));
    }
}
