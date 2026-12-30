package ma.nobti.booking.application.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/** "Did they come?", for several appointments at once. */
public record AppointmentOutcomesRequest(@NotEmpty @Size(max = 50) List<@Valid @NotNull Answer> answers) {

    public record Answer(@NotNull UUID appointmentId, @NotNull Boolean came) {}
}
