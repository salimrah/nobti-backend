package ma.nobti.payment.infra.persistence;

import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.port.PaymentOperationRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaPaymentOperationRepository
        extends JpaRepository<PaymentOperation, UUID>, PaymentOperationRepository {
}
