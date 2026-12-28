package ma.nobti.payment.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class CreateCheckoutRequest {
    @NotNull
    private String providerId;

    private String serviceId;

    /** Only used without a service (gift cards); otherwise the server takes the price of the service. */
    @DecimalMin("1.00")
    @Digits(integer = 8, fraction = 2)
    private BigDecimal amount;

    private String returnUrl;
}
