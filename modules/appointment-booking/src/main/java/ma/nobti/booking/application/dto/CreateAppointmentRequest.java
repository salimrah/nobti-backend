package ma.nobti.booking.application.dto;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.Instant;

@Data
@AllArgsConstructor
public class CreateAppointmentRequest {
    @NotNull
    private String providerId;

    private String serviceId;

    @NotNull
    @Future
    private Instant startTime;

    /** Ignored: the service sets the length. Kept because the app still sends it. */
    private Instant endTime;

    @Size(max = 500)
    private String notes;
}
