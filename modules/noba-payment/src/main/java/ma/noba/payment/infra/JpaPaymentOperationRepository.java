package ma.noba.payment.infra;

import ma.noba.payment.domain.model.PaymentOperation;
import ma.noba.payment.domain.port.PaymentOperationRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaPaymentOperationRepository
        extends JpaRepository<PaymentOperation, UUID>, PaymentOperationRepository {
}
