package ma.nobti.payment.infra.gateway;

import ma.nobti.payment.domain.model.Payout;
import ma.nobti.payment.domain.model.PaymentTransaction;
import com.stripe.Stripe;
import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.IdempotencyException;
import com.stripe.exception.InvalidRequestException;
import com.sun.net.httpserver.HttpServer;
import ma.nobti.payment.domain.model.PaymentOperation;
import ma.nobti.payment.domain.port.PaymentRejectedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the real Stripe client against a local server. */
class StripeIdempotencyTest {

    private final StripePaymentAdapter adapter = new StripePaymentAdapter();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final String previousKey = Stripe.apiKey;
    private HttpServer server;
    private volatile int status = 200;
    private volatile String response = "{}";

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath()
                    + " key=" + exchange.getRequestHeaders().getFirst("Idempotency-Key")
                    + " " + URLDecoder.decode(body, StandardCharsets.UTF_8));
            boolean reversal = exchange.getRequestMethod().equals("POST")
                    && exchange.getRequestURI().getPath().endsWith("/reversals");
            String answer = reversal ? "{\"id\": \"trr_1\", \"object\": \"transfer_reversal\"}" : response;
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        Stripe.overrideApiBase("http://127.0.0.1:" + server.getAddress().getPort());
        Stripe.apiKey = "fake";
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
        Stripe.overrideApiBase(Stripe.LIVE_API_BASE);
        Stripe.apiKey = previousKey;
    }

    @Test
    void sendsTheOperationIdAsIdempotencyKey() {
        response = """
                {"id": "tr_1", "object": "transfer"}""";
        assertThat(adapter.transferToProvider("op-1", "ch_1", "acct_1", new BigDecimal("190.00"), "MAD"))
                .isEqualTo("tr_1");
        assertThat(requests.get(0)).startsWith("POST /v1/transfers key=op-1 ")
                .contains("amount=19000", "currency=mad", "source_transaction=ch_1", "metadata[operation_id]=op-1");

        response = """
                {"id": "re_1", "object": "refund", "status": "succeeded"}""";
        assertThat(adapter.processRefund("op-2", "pi_1", new BigDecimal("40.00"))).isEqualTo("re_1");
        assertThat(requests.get(1)).startsWith("POST /v1/refunds key=op-2 ").contains("amount=4000");

        response = """
                {"id": "tr_1", "object": "transfer",
                 "reversals": {"object": "list", "url": "/v1/transfers/tr_1/reversals", "data": []}}""";
        assertThat(adapter.reverseProviderTransfer("op-3", "tr_1", new BigDecimal("38.00"))).isEqualTo("trr_1");
        assertThat(requests.get(3)).startsWith("POST /v1/transfers/tr_1/reversals key=op-3 ").contains("amount=3800");
    }

    @Test
    void onlyARefusalMeansThatNoMoneyMoved() {
        response = """
                {"error": {"type": "invalid_request_error", "message": "no"}}""";
        status = 400;
        assertThatThrownBy(this::refund).isInstanceOf(PaymentRejectedException.class);
        for (int unclear : new int[]{409, 429, 500, 503}) {
            status = unclear;
            assertThatThrownBy(this::refund).isInstanceOf(IllegalStateException.class)
                    .isNotInstanceOf(PaymentRejectedException.class);
        }
        assertThat(StripePaymentAdapter.failure("x", new ApiConnectionException("timeout")))
                .isNotInstanceOf(PaymentRejectedException.class);
        assertThat(StripePaymentAdapter.failure("x", new IdempotencyException("other parameters", null, null, 400)))
                .isNotInstanceOf(PaymentRejectedException.class);
        assertThat(StripePaymentAdapter.failure("x", new InvalidRequestException("no", null, null, null, 404, null)))
                .isInstanceOf(PaymentRejectedException.class);
    }

    @Test
    void aFailedRefundIsNotReportedAsDone() {
        response = """
                {"id": "re_1", "object": "refund", "status": "failed", "failure_reason": "expired_or_canceled_card"}""";
        assertThatThrownBy(this::refund).isInstanceOf(PaymentRejectedException.class);
    }

    @Test
    void findsAnEarlierResultByOperationId() {
        PaymentTransaction transaction = new PaymentTransaction(
                UUID.randomUUID(), UUID.randomUUID(), null, "MAD", new BigDecimal("200.00"));
        transaction.markSucceeded("pi_1", "ch_1", new BigDecimal("10.00"));
        PaymentOperation operation = PaymentOperation.transfer(Payout.of(transaction), "acct_1");
        ReflectionTestUtils.setField(operation, "id", UUID.randomUUID());
        response = """
                {"object": "list", "url": "/v1/transfers", "has_more": false, "data": [
                  {"id": "tr_other", "object": "transfer", "metadata": {}},
                  {"id": "tr_mine", "object": "transfer", "metadata": {"operation_id": "%s"}}]}
                """.formatted(operation.getId());
        assertThat(adapter.findResult(operation)).contains("tr_mine");

        ReflectionTestUtils.setField(operation, "id", UUID.randomUUID());
        assertThat(adapter.findResult(operation)).isEmpty();
    }

    private String refund() {
        return adapter.processRefund("op", "pi_1", new BigDecimal("40.00"));
    }
}
