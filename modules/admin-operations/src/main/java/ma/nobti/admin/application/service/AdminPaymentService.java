package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.admin.application.dto.AdminPayoutView;
import ma.nobti.admin.application.dto.AdminTransactionDetailView;
import ma.nobti.admin.application.dto.AdminTransactionView;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.port.AdminPaymentPort;
import ma.nobti.shared.domain.port.AdminProviderPort;
import ma.nobti.shared.domain.port.AdminUserDirectoryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/** Payments, refunds and payouts. */
@Service
@RequiredArgsConstructor
public class AdminPaymentService {

    private final AdminProviderPort adminProviderPort;
    private final AdminUserDirectoryPort adminUserDirectoryPort;
    private final AdminAuditService auditService;
    private final AdminPaymentPort adminPaymentPort;
    private final AdminActors actors;

    @Transactional(readOnly = true)
    public String exportTransactions(String status) {
        PagedResponse<AdminPaymentPort.TransactionRow> rows =
                adminPaymentPort.searchTransactions(status == null ? "" : status, 0, 5000);
        StringBuilder csv = new StringBuilder(
                "id,user_id,provider_id,amount,fee,net,currency,status,payment_intent,created_at,completed_at\n");
        for (AdminPaymentPort.TransactionRow row : rows.content()) {
            csv.append(Csv.row(row.id(), row.userId(), row.providerId(), row.amount(), row.fee(),
                    row.netAmount(), row.currency(), row.status(), row.paymentIntentId(),
                    row.createdAt(), row.completedAt())).append('\n');
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public String exportPayouts(String status) {
        PagedResponse<AdminPaymentPort.PayoutRow> rows =
                adminPaymentPort.searchPayouts(status == null ? "" : status, 0, 5000);
        StringBuilder csv = new StringBuilder("id,provider_id,amount,currency,status,transfer_id,created_at,paid_at\n");
        for (AdminPaymentPort.PayoutRow row : rows.content()) {
            csv.append(Csv.row(row.id(), row.providerId(), row.amount(), row.currency(), row.status(),
                    row.transferId(), row.createdAt(), row.paidAt())).append('\n');
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminTransactionView> searchTransactions(String status, int page, int size) {
        PagedResponse<AdminPaymentPort.TransactionRow> rows =
                adminPaymentPort.searchTransactions(status, page, size);
        Map<UUID, String> providerNames = adminProviderPort.names(
                rows.content().stream().map(AdminPaymentPort.TransactionRow::providerId).distinct().toList());
        Map<UUID, String> clientNames = adminUserDirectoryPort.displayNames(
                rows.content().stream().map(AdminPaymentPort.TransactionRow::userId).distinct().toList());
        return PagedResponse.of(
                rows.content().stream().map(row -> new AdminTransactionView(
                        row.id(), row.userId(), clientNames.getOrDefault(row.userId(), "Client"),
                        row.providerId(), providerNames.getOrDefault(row.providerId(), "Provider"),
                        row.amount(), row.fee(), row.netAmount(), row.currency(), row.status(),
                        row.paymentIntentId(), row.failureMessage(), row.createdAt(), row.completedAt()))
                        .toList(),
                rows.page(), rows.size(), rows.totalElements());
    }

    @Transactional(readOnly = true)
    public PagedResponse<AdminPayoutView> searchPayouts(String status, int page, int size) {
        PagedResponse<AdminPaymentPort.PayoutRow> rows = adminPaymentPort.searchPayouts(status, page, size);
        Map<UUID, String> providerNames = adminProviderPort.names(
                rows.content().stream().map(AdminPaymentPort.PayoutRow::providerId).distinct().toList());
        return PagedResponse.of(
                rows.content().stream().map(row -> new AdminPayoutView(
                        row.id(), row.providerId(), providerNames.getOrDefault(row.providerId(), "Provider"),
                        row.amount(), row.currency(), row.status(), row.transferId(),
                        row.createdAt(), row.paidAt()))
                        .toList(),
                rows.page(), rows.size(), rows.totalElements());
    }

    @Transactional(readOnly = true)
    public AdminTransactionDetailView transactionDetail(UUID transactionId) {
        AdminPaymentPort.TransactionDetail detail = adminPaymentPort.findTransactionDetail(transactionId)
                .orElseThrow(() -> new NoSuchElementException("Transaction not found"));
        String clientName = adminUserDirectoryPort.displayNames(List.of(detail.userId()))
                .getOrDefault(detail.userId(), "Client");
        String providerName = adminProviderPort.names(List.of(detail.providerId()))
                .getOrDefault(detail.providerId(), "Provider");
        return new AdminTransactionDetailView(
                detail.id(), detail.userId(), clientName, detail.providerId(), providerName,
                detail.serviceId(), detail.amount(), detail.fee(), detail.netAmount(),
                detail.refundedAmount(), detail.refundReason(), detail.currency(), detail.status(),
                detail.paymentIntentId(), detail.chargeId(), detail.transferId(),
                detail.failureMessage(), detail.createdAt(), detail.completedAt());
    }

    public void refundTransaction(UUID actorId, String actorLabel, UUID transactionId) {
        refundTransaction(actorId, actorLabel, transactionId, null, null);
    }

    /** Not transactional: the payment module calls the payment provider and commits its own steps. */
    public void refundTransaction(UUID actorId, String actorLabel, UUID transactionId,
                                  java.math.BigDecimal amount, String reason) {
        AdminPaymentPort.TransactionDetail before = adminPaymentPort.findTransactionDetail(transactionId)
                .orElseThrow(() -> new NoSuchElementException("Transaction not found"));
        RuntimeException failure = attempt(() -> adminPaymentPort.refund(transactionId, amount, reason));
        AdminPaymentPort.TransactionDetail after = adminPaymentPort.findTransactionDetail(transactionId)
                .orElse(before);
        Map<String, Object> metadata = AuditMetadata.statusChange(before.status(), after.status());
        metadata.put("amount", before.amount());
        metadata.put(failure == null ? "refunded" : "requested", amount == null ? before.amount() : amount);
        metadata.put("totalRefunded", after.refundedAmount());
        if (reason != null && !reason.isBlank()) {
            metadata.put("reason", reason.trim());
        }
        metadata.put("currency", before.currency());
        metadata.put("providerId", before.providerId().toString());
        if (failure != null) {
            metadata.put("error", String.valueOf(failure.getMessage()));
        }
        auditService.record(actorId, actors.nameOf(actorId, actorLabel),
                failure == null ? "PAYMENT_REFUNDED" : "PAYMENT_REFUND_ATTEMPTED",
                "PAYMENT", transactionId, metadata);
        if (failure != null) {
            throw failure;
        }
    }

    public void retryPayout(UUID actorId, String actorLabel, UUID payoutId) {
        AdminPaymentPort.PayoutRow before = adminPaymentPort.findPayout(payoutId)
                .orElseThrow(() -> new NoSuchElementException("Payout not found"));
        RuntimeException failure = attempt(() -> adminPaymentPort.retryPayout(payoutId));
        String after = adminPaymentPort.findPayout(payoutId).orElse(before).status();
        Map<String, Object> metadata = AuditMetadata.statusChange(before.status(), after);
        metadata.put("amount", before.amount());
        metadata.put("currency", before.currency());
        metadata.put("providerId", before.providerId().toString());
        if (failure != null) {
            metadata.put("error", String.valueOf(failure.getMessage()));
        }
        auditService.record(actorId, actors.nameOf(actorId, actorLabel),
                failure == null ? "PAYOUT_RETRIED" : "PAYOUT_RETRY_ATTEMPTED",
                "PAYOUT", payoutId, metadata);
        if (failure != null) {
            throw failure;
        }
    }

    /** A failed attempt may still be completed later by the payment module, so it is audited too. */
    private static RuntimeException attempt(Runnable action) {
        try {
            action.run();
            return null;
        } catch (RuntimeException e) {
            return e;
        }
    }
}
