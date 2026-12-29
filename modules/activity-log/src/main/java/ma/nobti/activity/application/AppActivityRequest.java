package ma.nobti.activity.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** @param sentAt by the clock of the phone, to find out how wrong it is */
public record AppActivityRequest(@NotNull Instant sentAt,
                                 @NotEmpty @Size(max = 50) List<@Valid @NotNull Sent> events) {

    /** @param id made by the phone, so that sending twice does no harm */
    public record Sent(@NotNull UUID id, @NotNull @Size(max = 60) String name, @NotNull Instant occurredAt,
                       UUID sessionId, UUID providerId, @Size(max = 10) Map<String, Object> props) {}
}
