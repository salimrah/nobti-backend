package ma.nobti.payment.domain.port;

import ma.nobti.payment.domain.model.PaymentOperation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Operations change only while the row of their payment transaction is locked. */
public interface PaymentOperationRepository {

    PaymentOperation save(PaymentOperation operation);

    Optional<PaymentOperation> findById(UUID id);

    List<PaymentOperation> findByTransactionId(UUID transactionId);

    List<PaymentOperation> findByDependsOn(UUID operationId);

    List<PaymentOperation> findTop100ByStatusAndCreatedAtBeforeOrderByCreatedAt(
            PaymentOperation.Status status, Instant createdBefore);
}
