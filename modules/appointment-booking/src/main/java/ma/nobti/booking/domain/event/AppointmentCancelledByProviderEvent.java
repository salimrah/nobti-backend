package ma.nobti.booking.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import ma.nobti.shared.domain.event.BaseDomainEvent;

import java.time.Instant;
import java.util.UUID;

/** The business cancelled, so the client must hear about it. The name and the zone are those of that moment. */
public class AppointmentCancelledByProviderEvent extends BaseDomainEvent {

    private final UUID appointmentId;
    private final UUID clientId;
    private final UUID providerId;
    private final String providerName;
    private final Instant startTime;
    private final String timeZone;

    @JsonCreator
    public AppointmentCancelledByProviderEvent(
            @JsonProperty("appointmentId") UUID appointmentId,
            @JsonProperty("clientId") UUID clientId,
            @JsonProperty("providerId") UUID providerId,
            @JsonProperty("providerName") String providerName,
            @JsonProperty("startTime") Instant startTime,
            @JsonProperty("timeZone") String timeZone) {
        this.appointmentId = appointmentId;
        this.clientId = clientId;
        this.providerId = providerId;
        this.providerName = providerName;
        this.startTime = startTime;
        this.timeZone = timeZone;
    }

    public UUID appointmentId() { return appointmentId; }
    public UUID clientId() { return clientId; }
    public UUID providerId() { return providerId; }
    public String providerName() { return providerName; }
    public Instant startTime() { return startTime; }
    public String timeZone() { return timeZone; }

    @Override
    public String eventType() { return "appointment.cancelled_by_provider"; }
}
