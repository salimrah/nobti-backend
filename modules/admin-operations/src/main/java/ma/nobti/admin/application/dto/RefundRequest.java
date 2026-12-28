package ma.nobti.admin.application.dto;

import java.math.BigDecimal;

/** A null amount refunds everything still refundable. */
public record RefundRequest(BigDecimal amount, String reason) {
}
