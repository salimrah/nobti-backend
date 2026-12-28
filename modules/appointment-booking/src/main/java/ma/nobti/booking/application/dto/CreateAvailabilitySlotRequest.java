package ma.nobti.booking.application.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;

@Data
@AllArgsConstructor
public class CreateAvailabilitySlotRequest {
    /** Set by the server to the caller's own profile. */
    private String providerId;

    private Integer dayOfWeek;

    private LocalDate specificDate;

    @NotNull
    private LocalTime startTime;

    @NotNull
    private LocalTime endTime;
}
