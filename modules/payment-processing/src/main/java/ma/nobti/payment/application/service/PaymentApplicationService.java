package ma.nobti.payment.application.service;

import ma.nobti.shared.domain.Brand;
import ma.nobti.shared.domain.PlatformCurrency;
import lombok.RequiredArgsConstructor;
import ma.nobti.payment.application.dto.*;
import ma.nobti.payment.domain.model.*;
import ma.nobti.payment.domain.port.*;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.ValidationException;
import org.springframework.data.domain.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentApplicationService {

    private static final BigDecimal NOBA_FEE_PERCENTAGE = new BigDecimal("0.05");

    private final PaymentTransactionRepository transactionRepository;
    private final PayoutRepository payoutRepository;
    private final ProviderPayoutSettingsRepository payoutSettingsRepository;
    private final PaymentGatewayPort paymentGateway;
    private final ProviderServicePricePort providerServicePricePort;
    private final PaymentOperationRepository operations;
    private final PaymentOperationExecutor executor;
    private final TransactionTemplate dbTransaction;
    private final Brand brand;

    /** Not transactional: no database connection is held during the call to the payment provider. */
    public CheckoutResponse createCheckout(UUID userId, CreateCheckoutRequest request) {
        UUID providerId = UUID.fromString(request.getProviderId());
        UUID serviceId = request.getServiceId() != null ? UUID.fromString(request.getServiceId()) : null;

        // Server-authoritative pricing: when a service is purchased, the amount is taken from the
        // provider's service definition and the client-supplied amount is ignored. Only ad-hoc
        // payments without a service (e.g. gift cards) may specify an amount.
        BigDecimal amount;
        if (serviceId != null) {
            amount = providerServicePricePort.findActiveServicePrice(providerId, serviceId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_SERVICE_NOT_FOUND,
                    "Service not found for provider"));
        } else {
            if (request.getAmount() == null) {
                throw new ValidationException(ErrorCode.VALIDATION_ERROR,
                    "amount is required when no service is specified");
            }
            amount = request.getAmount();
        }

        PaymentTransaction transaction = new PaymentTransaction(
            userId,
            providerId,
            serviceId,
            PlatformCurrency.CODE,
            amount
        );
        transaction = transactionRepository.save(transaction);

        String clientSecret;
        try {
            clientSecret = paymentGateway.createPaymentIntent(transaction, null, request.getReturnUrl());
        } catch (RuntimeException e) {
            transaction.markFailed("The payment could not be started");
            transactionRepository.save(transaction);
            throw e;
        }
        transaction = transactionRepository.save(transaction);

        return new CheckoutResponse(
            transaction.getStripePaymentIntentId(),
            clientSecret,
            transaction.getId().toString(),
            transaction.getStatus().name()
        );
    }

    /**
     * Settles the payment, then pays the provider. A failed transfer does not fail the payment: it stays
     * stored as an operation and is retried.
     */
    public void handlePaymentSuccess(String stripePaymentIntentId, String stripeChargeId,
                                     BigDecimal receivedAmount, String receivedCurrency) {
        UUID transfer = dbTransaction.execute(status ->
            settle(stripePaymentIntentId, stripeChargeId, receivedAmount, receivedCurrency));
        if (transfer != null) {
            try {
                executor.execute(transfer);
            } catch (RuntimeException e) {
                log.error("Payment {} is settled, but the provider is not paid yet: {}",
                    stripePaymentIntentId, e.getMessage());
            }
        }
    }

    /** @return the transfer to the provider that must now be carried out, or null */
    private UUID settle(String stripePaymentIntentId, String stripeChargeId,
                        BigDecimal receivedAmount, String receivedCurrency) {
        // Pessimistic lock + terminal-status guard make this idempotent under concurrent or
        // replayed Stripe deliveries (previously a replay after a refund triggered a second transfer).
        PaymentTransaction transaction = transactionRepository
            .findByStripePaymentIntentIdForUpdate(stripePaymentIntentId)
            .orElseThrow(() -> new IllegalArgumentException("Transaction not found for PI: " + stripePaymentIntentId));

        if (isTerminal(transaction.getStatus())) {
            log.warn("Ignoring duplicate payment success webhook: PI={}, status={}", stripePaymentIntentId, transaction.getStatus());
            return null;
        }

        // Do not hand out goods or pay the provider for a different sum. The failed webhook stays visible
        // in the console, where an operator can refund or replay it.
        if (receivedAmount == null || receivedAmount.compareTo(transaction.getAmount()) != 0
                || !transaction.getCurrency().equalsIgnoreCase(receivedCurrency)) {
            throw new IllegalStateException("Payment %s received %s %s, but %s %s was expected".formatted(
                stripePaymentIntentId, receivedAmount, receivedCurrency,
                transaction.getAmount(), transaction.getCurrency()));
        }

        BigDecimal fee = transaction.getAmount().multiply(NOBA_FEE_PERCENTAGE)
                .setScale(2, java.math.RoundingMode.HALF_UP);
        transaction.markSucceeded(stripePaymentIntentId, stripeChargeId, fee);
        transactionRepository.save(transaction);

        ProviderPayoutSettings settings = payoutSettingsRepository.findByProviderId(transaction.getProviderId()).orElse(null);
        if (settings == null || !settings.isPayoutsEnabled() || transaction.getNetAmount().signum() <= 0) {
            return null;
        }
        Payout payout = new Payout(transaction.getProviderId(), transaction.getNetAmount(), transaction.getCurrency());
        payout.setTransactionId(transaction.getId());
        payout.setSourceChargeId(transaction.getStripeChargeId());
        return planTransfer(payoutRepository.save(payout), settings);
    }

    private UUID planTransfer(Payout payout, ProviderPayoutSettings settings) {
        // Transfer from the charge id (not the PaymentIntent) and in the payment's own currency.
        PaymentOperation transfer = new PaymentOperation(PaymentOperation.Type.TRANSFER, payout.getTransactionId(),
            payout.getAmount(), payout.getCurrency(), payout.getSourceChargeId());
        transfer.setPayoutId(payout.getId());
        transfer.setDestinationRef(settings.getStripeAccountId());
        return operations.save(transfer).getId();
    }

    @Transactional
    public void handlePaymentFailure(String stripePaymentIntentId, String failureMessage) {
        PaymentTransaction transaction = transactionRepository
            .findByStripePaymentIntentIdForUpdate(stripePaymentIntentId)
            .orElseThrow(() -> new IllegalArgumentException("Transaction not found for PI: " + stripePaymentIntentId));

        // Never downgrade an already-settled transaction from a late/replayed failure event.
        if (transaction.getStatus() == PaymentStatus.FAILED || transaction.getStatus() == PaymentStatus.SUCCEEDED
                || transaction.getStatus() == PaymentStatus.REFUNDED
                || transaction.getStatus() == PaymentStatus.PARTIALLY_REFUNDED) {
            log.warn("Ignoring payment failure webhook for settled transaction: PI={}, status={}",
                    stripePaymentIntentId, transaction.getStatus());
            return;
        }

        transaction.markFailed(failureMessage);
        transactionRepository.save(transaction);
    }

    private static boolean isTerminal(PaymentStatus status) {
        return status == PaymentStatus.SUCCEEDED
                || status == PaymentStatus.REFUNDED
                || status == PaymentStatus.PARTIALLY_REFUNDED;
    }

    public PaymentTransaction getTransaction(UUID transactionId) {
        return transactionRepository.findById(transactionId)
            .orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + transactionId));
    }

    public Page<PaymentTransaction> getUserTransactions(UUID userId, int page, int size) {
        return transactionRepository.findByUserId(userId, newestFirst(page, size));
    }

    public Page<PaymentTransaction> getProviderTransactions(UUID providerId, int page, int size) {
        return transactionRepository.findByProviderId(providerId, newestFirst(page, size));
    }

    @Transactional
    public PayoutSettingsResponse getOrCreatePayoutSettings(UUID providerId) {
        ProviderPayoutSettings settings = payoutSettingsRepository
            .findByProviderId(providerId)
            .orElseGet(() -> {
                ProviderPayoutSettings newSettings = new ProviderPayoutSettings(providerId);
                return payoutSettingsRepository.save(newSettings);
            });

        String accountLink = null;
        if (!settings.isPayoutsEnabled()) {
            accountLink = paymentGateway.createAccountLink(
                providerId,
                brand.link("/provider/payouts"),
                brand.link("/provider/payouts")
            );
        }

        return new PayoutSettingsResponse(
            providerId.toString(),
            settings.isPayoutsEnabled(),
            settings.getStripeAccountId() != null,
            accountLink
        );
    }

    @Transactional
    public void updateStripeAccount(UUID providerId, String stripeAccountId) {
        ProviderPayoutSettings settings = payoutSettingsRepository
            .findByProviderId(providerId)
            .orElseThrow(() -> new IllegalArgumentException("Payout settings not found for provider: " + providerId));

        // Only enable payouts if Stripe confirms the connected account can receive them.
        boolean verified = paymentGateway.accountPayoutsEnabled(stripeAccountId);
        settings.updateStripeAccount(stripeAccountId, verified);
        payoutSettingsRepository.save(settings);
    }

    public Page<Payout> getProviderPayouts(UUID providerId, int page, int size) {
        return payoutRepository.findByProviderId(providerId, newestFirst(page, size));
    }

    public void processRefund(UUID transactionId) {
        processRefund(transactionId, null, null);
    }

    /**
     * Refunds all or part of a captured payment. A partial refund reverses the provider's net share
     * of that amount, so the platform never pays out more than it keeps.
     *
     * <p>If an earlier refund of this payment has no confirmed outcome yet, that one is continued instead
     * of starting another.
     */
    public void processRefund(UUID transactionId, BigDecimal amount, String reason) {
        UUID refund = dbTransaction.execute(status -> planRefund(transactionId, amount, reason));
        executor.execute(refund);
    }

    private UUID planRefund(UUID transactionId, BigDecimal amount, String reason) {
        // Row lock + status guard prevent two concurrent refunds from both passing the check.
        PaymentTransaction transaction = transactionRepository.findByIdForUpdate(transactionId)
            .orElseThrow(() -> new IllegalArgumentException("Transaction not found: " + transactionId));
        List<PaymentOperation> earlier = operations.findByTransactionId(transactionId);
        for (PaymentOperation operation : earlier) {
            if (operation.isPending(PaymentOperation.Type.REFUND)) {
                if (amount != null && amount.compareTo(operation.getAmount()) != 0) {
                    throw new IllegalStateException("A refund of %s is still in progress for this payment"
                        .formatted(operation.getAmount()));
                }
                return operation.getId();
            }
            if (operation.isPending(PaymentOperation.Type.TRANSFER)) {
                throw new IllegalStateException(
                    "The provider is still being paid for this payment. Try the refund again in a few minutes");
            }
        }
        if (transaction.getStatus() != PaymentStatus.SUCCEEDED
                && transaction.getStatus() != PaymentStatus.PARTIALLY_REFUNDED) {
            throw new IllegalStateException("Only captured or partially refunded transactions can be refunded");
        }
        BigDecimal refundable = transaction.refundable();
        if (refundable.signum() <= 0) {
            throw new IllegalStateException("This transaction has already been fully refunded");
        }
        BigDecimal refundAmount = amount == null ? refundable : amount;
        if (refundAmount.signum() <= 0) {
            throw new IllegalArgumentException("Refund amount must be positive");
        }
        if (refundAmount.compareTo(refundable) > 0) {
            throw new IllegalArgumentException("Refund amount exceeds the refundable balance (" + refundable + ")");
        }

        PaymentOperation refund = new PaymentOperation(PaymentOperation.Type.REFUND, transactionId,
            refundAmount, transaction.getCurrency(), transaction.getStripePaymentIntentId());
        refund.setReason(reason);
        // Claw back the provider's net share of the refund first, so a refund cannot leave the
        // platform having both returned the customer's money and paid the provider out.
        BigDecimal reversalAmount = reversalFor(transaction, refundAmount, earlier);
        if (reversalAmount.signum() > 0) {
            PaymentOperation reversal = new PaymentOperation(PaymentOperation.Type.REVERSAL, transactionId,
                reversalAmount, transaction.getCurrency(), transaction.getStripeTransferId());
            refund.setDependsOn(operations.save(reversal).getId());
        }
        return operations.save(refund).getId();
    }

    /** The provider's share of everything refunded so far, minus what was already taken back. */
    private BigDecimal reversalFor(PaymentTransaction transaction, BigDecimal refundAmount,
                                   List<PaymentOperation> earlier) {
        if (transaction.getStripeTransferId() == null) {
            return BigDecimal.ZERO;
        }
        boolean alreadyReversed = payoutRepository.findByStripeTransferId(transaction.getStripeTransferId())
            .filter(payout -> payout.getStatus() == PayoutStatus.REVERSED).isPresent();
        if (alreadyReversed) {
            return BigDecimal.ZERO;
        }
        BigDecimal refunded = transaction.getAmount().subtract(transaction.refundable()).add(refundAmount);
        BigDecimal feeShare = transaction.getFee() == null ? BigDecimal.ZERO
            : transaction.getFee().multiply(refunded)
                .divide(transaction.getAmount(), 2, java.math.RoundingMode.HALF_UP);
        BigDecimal takenBack = earlier.stream()
            .filter(operation -> operation.getType() == PaymentOperation.Type.REVERSAL
                && operation.getStatus() == PaymentOperation.Status.SUCCEEDED)
            .map(PaymentOperation::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return refunded.subtract(feeShare).subtract(takenBack);
    }

    /** Pays the provider again after a transfer that certainly did not happen. */
    public void retryPayout(UUID payoutId) {
        UUID transactionId = payoutRepository.findById(payoutId)
            .orElseThrow(() -> new IllegalArgumentException("Payout not found: " + payoutId))
            .getTransactionId();
        if (transactionId == null) {
            throw new IllegalStateException("This payout is not linked to a payment");
        }
        UUID transfer = dbTransaction.execute(status -> planPayoutRetry(payoutId, transactionId));
        executor.execute(transfer);
    }

    private UUID planPayoutRetry(UUID payoutId, UUID transactionId) {
        PaymentTransaction transaction = transactionRepository.findByIdForUpdate(transactionId).orElseThrow();
        Payout payout = payoutRepository.findByIdForUpdate(payoutId).orElseThrow();
        if (payout.getStatus() != PayoutStatus.FAILED) {
            throw new IllegalStateException("Only failed payouts can be retried");
        }
        if (payout.getSourceChargeId() == null) {
            throw new IllegalStateException("This payout has no source charge to retry from");
        }
        boolean refundPending = operations.findByTransactionId(transactionId).stream()
            .anyMatch(operation -> operation.isPending(PaymentOperation.Type.REFUND));
        if (transaction.getStatus() != PaymentStatus.SUCCEEDED || refundPending) {
            throw new IllegalStateException("The payment was refunded, so the provider cannot be paid in full");
        }
        ProviderPayoutSettings settings = payoutSettingsRepository.findByProviderId(payout.getProviderId())
            .filter(ProviderPayoutSettings::isPayoutsEnabled)
            .orElseThrow(() -> new IllegalStateException("Provider payouts are not enabled"));
        payout.markPending();
        return planTransfer(payoutRepository.save(payout), settings);
    }

    /**
     * Applies a Stripe transfer event to the matching payout. A reversed transfer means the money
     * was clawed back, otherwise the payout is settled.
     *
     * @return true when a payout was found and updated
     */
    @Transactional
    public boolean handleTransferEvent(String transferId, boolean reversed) {
        if (transferId == null) {
            return false;
        }
        Payout payout = payoutRepository.findByStripeTransferId(transferId).orElse(null);
        if (payout == null) {
            log.warn("No payout recorded for Stripe transfer {}", transferId);
            return false;
        }
        if (reversed) {
            payout.markReversed();
        } else if (payout.getStatus() != PayoutStatus.PAID && payout.getStatus() != PayoutStatus.REVERSED) {
            payout.markPaid();
        }
        payoutRepository.save(payout);
        return true;
    }

    /** Keeps the payout-enabled flag in sync with Stripe Connect account updates. */
    @Transactional
    public boolean handleAccountUpdated(String stripeAccountId, boolean payoutsEnabled) {
        if (stripeAccountId == null) {
            return false;
        }
        ProviderPayoutSettings settings = payoutSettingsRepository
                .findByStripeAccountId(stripeAccountId).orElse(null);
        if (settings == null) {
            log.debug("Ignoring Stripe account.updated for unknown account {}", stripeAccountId);
            return false;
        }
        settings.updateStripeAccount(stripeAccountId, payoutsEnabled);
        payoutSettingsRepository.save(settings);
        return true;
    }

    private static PageRequest newestFirst(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
            Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
