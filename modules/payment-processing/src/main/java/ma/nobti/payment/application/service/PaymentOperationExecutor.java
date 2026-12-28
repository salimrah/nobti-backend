package ma.nobti.payment.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.model.PaymentTransaction;
import ma.nobti.payment.domain.model.Payout;
import ma.nobti.payment.domain.port.PaymentGatewayPort;
import ma.nobti.payment.domain.port.PaymentOperationRepository;
import ma.nobti.payment.domain.port.PaymentRejectedException;
import ma.nobti.payment.domain.port.PaymentTransactionRepository;
import ma.nobti.payment.domain.port.PayoutRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Carries out stored payment operations: claim it, call the provider with no database transaction
 * open, then record the outcome. If the outcome is unknown the operation stays pending, and is
 * repeated with the same idempotency key.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentOperationExecutor {

    /** Stripe may forget an idempotency key after 24 hours. After that, look before calling again. */
    static final Duration KEY_LIFETIME = Duration.ofHours(23);
    /** Longer than one gateway call can take, so only a crashed attempt is taken over. */
    private static final Duration CLAIM = Duration.ofMinutes(5);
    private static final Duration RETRY_AFTER = Duration.ofMinutes(1);

    private final PaymentOperationRepository operations;
    private final PaymentTransactionRepository transactions;
    private final PayoutRepository payouts;
    private final PaymentGatewayPort gateway;
    private final TransactionTemplate transaction;

    /**
     * Returns once the operation succeeded, and throws otherwise. Inside a database transaction it does
     * nothing: that transaction may still roll back, so {@link #retryPending()} does it after the commit.
     *
     * @throws PaymentRejectedException if the provider refused it; it will not be tried again
     */
    public void execute(UUID operationId) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return;
        }
        PaymentOperation stored = operations.findById(operationId).orElseThrow();
        if (stored.getDependsOn() != null) {
            execute(stored.getDependsOn());
        }
        PaymentOperation operation = transaction.execute(status -> claim(stored));
        if (operation == null) {
            return;
        }

        String result;
        try {
            result = isKeyExpired(operation) ? find(operation) : call(operation);
        } catch (PaymentRejectedException e) {
            log.error("Payment operation {} ({}) was refused: {}", operationId, operation.getType(), e.getMessage());
            transaction.executeWithoutResult(status -> fail(operation, e.getMessage()));
            throw e;
        } catch (RuntimeException e) {
            log.warn("Payment operation {} ({}) has no clear outcome", operationId, operation.getType(), e);
            transaction.executeWithoutResult(status -> release(operation, e.getMessage()));
            throw new IllegalStateException(
                    "The payment provider did not confirm the operation. It will be retried automatically.", e);
        }
        transaction.executeWithoutResult(status -> complete(operation, result));
    }

    /** Finishes what a crash, a timeout or an outage left open. */
    public void retryPending() {
        for (PaymentOperation operation : operations.findTop100ByStatusAndCreatedAtBeforeOrderByCreatedAt(
                PaymentOperation.Status.PENDING, Instant.now().minus(RETRY_AFTER))) {
            try {
                execute(operation.getId());
            } catch (RuntimeException e) {
                log.warn("Payment operation {} is not done: {}", operation.getId(), e.getMessage());
            }
        }
    }

    private static boolean isKeyExpired(PaymentOperation operation) {
        return operation.getFirstAttemptAt().isBefore(Instant.now().minus(KEY_LIFETIME));
    }

    private String find(PaymentOperation operation) {
        return gateway.findResult(operation).orElseThrow(() -> new PaymentRejectedException(
                "The payment provider never carried out this operation. Start it again."));
    }

    private String call(PaymentOperation operation) {
        String key = operation.getId().toString();
        return switch (operation.getType()) {
            case TRANSFER -> gateway.transferToProvider(key, operation.getSourceRef(),
                    operation.getDestinationRef(), operation.getAmount(), operation.getCurrency());
            case REVERSAL -> gateway.reverseProviderTransfer(key, operation.getSourceRef(), operation.getAmount());
            case REFUND -> gateway.processRefund(key, operation.getSourceRef(), operation.getAmount());
        };
    }

    /** @return null when the operation is already done */
    private PaymentOperation claim(PaymentOperation stored) {
        lockTransaction(stored);
        PaymentOperation operation = operations.findById(stored.getId()).orElseThrow();
        if (operation.getStatus() == PaymentOperation.Status.SUCCEEDED) {
            return null;
        }
        if (operation.getStatus() == PaymentOperation.Status.FAILED) {
            throw new PaymentRejectedException(operation.getLastError());
        }
        if (operation.getClaimedUntil() != null && operation.getClaimedUntil().isAfter(Instant.now())) {
            throw new IllegalStateException("This payment operation is already being processed");
        }
        operation.claim(CLAIM);
        return operations.save(operation);
    }

    private void complete(PaymentOperation claimed, String result) {
        PaymentTransaction payment = lockTransaction(claimed);
        PaymentOperation operation = operations.findById(claimed.getId()).orElseThrow();
        if (operation.getStatus() != PaymentOperation.Status.PENDING) {
            return;
        }
        operation.succeed(result);
        operations.save(operation);
        if (operation.getType() == PaymentOperation.Type.TRANSFER) {
            Payout payout = payouts.findByIdForUpdate(operation.getPayoutId()).orElseThrow();
            payout.markPaid(result);
            payouts.save(payout);
            payment.markTransferred(result);
            transactions.save(payment);
        } else if (operation.getType() == PaymentOperation.Type.REFUND) {
            payment.applyRefund(operation.getAmount(), operation.getReason());
            transactions.save(payment);
        }
        log.info("Payment operation {} ({}) done: {}", operation.getId(), operation.getType(), result);
    }

    private void fail(PaymentOperation claimed, String error) {
        lockTransaction(claimed);
        PaymentOperation operation = operations.findById(claimed.getId()).orElseThrow();
        if (operation.getStatus() != PaymentOperation.Status.PENDING) {
            return;
        }
        operation.fail(error);
        operations.save(operation);
        for (PaymentOperation dependent : operations.findByDependsOn(operation.getId())) {
            dependent.fail(error);
            operations.save(dependent);
        }
        if (operation.getType() == PaymentOperation.Type.TRANSFER) {
            Payout payout = payouts.findByIdForUpdate(operation.getPayoutId()).orElseThrow();
            payout.markFailed();
            payouts.save(payout);
        }
    }

    private void release(PaymentOperation claimed, String error) {
        lockTransaction(claimed);
        PaymentOperation operation = operations.findById(claimed.getId()).orElseThrow();
        if (operation.getStatus() == PaymentOperation.Status.PENDING) {
            operation.releaseAfter(error);
            operations.save(operation);
        }
    }

    private PaymentTransaction lockTransaction(PaymentOperation operation) {
        return transactions.findByIdForUpdate(operation.getTransactionId()).orElseThrow();
    }
}
