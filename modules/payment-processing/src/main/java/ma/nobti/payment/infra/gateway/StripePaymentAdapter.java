package ma.nobti.payment.infra.gateway;

import com.stripe.exception.IdempotencyException;
import com.stripe.exception.StripeException;
import com.stripe.model.*;
import com.stripe.net.RequestOptions;
import com.stripe.param.*;
import lombok.extern.slf4j.Slf4j;
import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.model.PaymentTransaction;
import ma.nobti.payment.domain.port.PaymentGatewayPort;
import ma.nobti.payment.domain.port.PaymentRejectedException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

@Slf4j
@Component
@ConditionalOnExpression("'${payment.gateway:stripe}' == 'stripe' && T(org.springframework.util.StringUtils).hasText('${app.stripe.secret-key:}')")
public class StripePaymentAdapter implements PaymentGatewayPort {

    private static final String OPERATION_ID = "operation_id";

    /**
     * Converts a major-unit amount to Stripe minor units, rounding to 2 decimals half-up and
     * rejecting lossy conversions instead of silently truncating.
     */
    static long toMinorUnits(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    static BigDecimal fromMinorUnits(Long amount) {
        return amount == null ? null : BigDecimal.valueOf(amount, 2);
    }

    @Override
    public String createPaymentIntent(PaymentTransaction transaction, String customerEmail, String returnUrl) {
        try {
            Map<String, String> metadata = new HashMap<>();
            metadata.put("transaction_id", transaction.getId().toString());
            metadata.put("provider_id", transaction.getProviderId().toString());
            metadata.put("user_id", transaction.getUserId().toString());

            PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(toMinorUnits(transaction.getAmount()))
                .setCurrency(transaction.getCurrency().toLowerCase(Locale.ROOT))
                .putAllMetadata(metadata)
                .setAutomaticPaymentMethods(
                    PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
                        .setEnabled(true)
                        .build()
                )
                .build();

            PaymentIntent paymentIntent = PaymentIntent.create(params,
                idempotent(transaction.getId().toString()));

            transaction.setStripePaymentIntentId(paymentIntent.getId());

            return paymentIntent.getClientSecret();
        } catch (StripeException e) {
            log.error("Failed to create Stripe PaymentIntent", e);
            throw new RuntimeException("Failed to create payment intent: " + e.getMessage(), e);
        }
    }

    @Override
    public String processRefund(String idempotencyKey, String gatewayPaymentIntentId, BigDecimal amount) {
        try {
            Refund refund = Refund.create(RefundCreateParams.builder()
                .setPaymentIntent(gatewayPaymentIntentId)
                .setAmount(toMinorUnits(amount))
                .putMetadata(OPERATION_ID, idempotencyKey)
                .build(), idempotent(idempotencyKey));
            if (isUnsuccessful(refund)) {
                throw new PaymentRejectedException("Stripe could not refund the payment: " + refund.getFailureReason());
            }
            return refund.getId();
        } catch (StripeException e) {
            throw failure("refund payment " + gatewayPaymentIntentId, e);
        }
    }

    @Override
    public String createAccountLink(UUID providerId, String returnUrl, String refreshUrl) {
        try {
            AccountCreateParams accountParams = AccountCreateParams.builder()
                .setType(AccountCreateParams.Type.EXPRESS)
                .putMetadata("provider_id", providerId.toString())
                .setBusinessType(AccountCreateParams.BusinessType.INDIVIDUAL)
                .build();

            Account account = Account.create(accountParams);

            AccountLinkCreateParams linkParams = AccountLinkCreateParams.builder()
                .setAccount(account.getId())
                .setRefreshUrl(refreshUrl)
                .setReturnUrl(returnUrl)
                .setType(AccountLinkCreateParams.Type.ACCOUNT_ONBOARDING)
                .build();

            AccountLink accountLink = AccountLink.create(linkParams);

            return accountLink.getUrl();
        } catch (StripeException e) {
            log.error("Failed to create Stripe account link for provider: {}", providerId, e);
            throw new RuntimeException("Failed to create account link: " + e.getMessage(), e);
        }
    }

    @Override
    public String transferToProvider(String idempotencyKey, String sourceChargeId, String gatewayAccountId,
                                     BigDecimal amount, String currency) {
        try {
            // A transfer's source must be a charge (not a PaymentIntent), and it must be in the
            // same currency as the charge.
            return Transfer.create(TransferCreateParams.builder()
                .setAmount(toMinorUnits(amount))
                .setCurrency(currency.toLowerCase(Locale.ROOT))
                .setDestination(gatewayAccountId)
                .setSourceTransaction(sourceChargeId)
                .putMetadata(OPERATION_ID, idempotencyKey)
                .build(), idempotent(idempotencyKey)).getId();
        } catch (StripeException e) {
            throw failure("transfer to account " + gatewayAccountId, e);
        }
    }

    @Override
    public boolean accountPayoutsEnabled(String gatewayAccountId) {
        try {
            Account account = Account.retrieve(gatewayAccountId);
            return Boolean.TRUE.equals(account.getPayoutsEnabled());
        } catch (StripeException e) {
            log.error("Failed to verify Stripe account: {}", gatewayAccountId, e);
            return false;
        }
    }

    @Override
    public String reverseProviderTransfer(String idempotencyKey, String gatewayTransferId, BigDecimal amount) {
        try {
            return Transfer.retrieve(gatewayTransferId).getReversals().create(
                TransferReversalCollectionCreateParams.builder()
                    .setAmount(toMinorUnits(amount))
                    .putMetadata(OPERATION_ID, idempotencyKey)
                    .build(), idempotent(idempotencyKey)).getId();
        } catch (StripeException e) {
            throw failure("reverse transfer " + gatewayTransferId, e);
        }
    }

    @Override
    public Optional<String> findResult(PaymentOperation operation) {
        try {
            String source = operation.getSourceRef();
            return switch (operation.getType()) {
                case TRANSFER -> find(operation, Transfer.list(TransferListParams.builder()
                    .setDestination(operation.getDestinationRef())
                    .setCreated(TransferListParams.Created.builder()
                        .setGte(operation.getCreatedAt().getEpochSecond()).build())
                    .build()), Transfer::getMetadata, Transfer::getId);
                case REVERSAL -> find(operation, Transfer.retrieve(source).getReversals()
                    .list(TransferReversalCollectionListParams.builder().build()),
                    TransferReversal::getMetadata, TransferReversal::getId);
                case REFUND -> find(operation, Refund.list(RefundListParams.builder()
                    .setPaymentIntent(source).build()),
                    refund -> isUnsuccessful(refund) ? null : refund.getMetadata(), Refund::getId);
            };
        } catch (StripeException e) {
            throw new IllegalStateException("Could not look up the operation at Stripe: " + e.getMessage(), e);
        }
    }

    private static <T extends HasId> Optional<String> find(
            PaymentOperation operation, StripeCollection<T> results,
            Function<T, Map<String, String>> metadata, Function<T, String> id) {
        for (T result : results.autoPagingIterable()) {
            Map<String, String> values = metadata.apply(result);
            if (values != null && operation.getId().toString().equals(values.get(OPERATION_ID))) {
                return Optional.of(id.apply(result));
            }
        }
        return Optional.empty();
    }

    private static boolean isUnsuccessful(Refund refund) {
        return "failed".equals(refund.getStatus()) || "canceled".equals(refund.getStatus());
    }

    private static RequestOptions idempotent(String key) {
        return RequestOptions.builder().setIdempotencyKey(key).build();
    }

    /** Only a refused request proves that no money moved. A timeout, conflict or 5xx proves nothing. */
    static RuntimeException failure(String action, StripeException e) {
        Integer status = e.getStatusCode();
        boolean refused = status != null && (status == 400 || status == 402 || status == 404)
            && !(e instanceof IdempotencyException);
        String message = "Stripe could not " + action + ": " + e.getMessage();
        return refused ? new PaymentRejectedException(message, e) : new IllegalStateException(message, e);
    }
}
