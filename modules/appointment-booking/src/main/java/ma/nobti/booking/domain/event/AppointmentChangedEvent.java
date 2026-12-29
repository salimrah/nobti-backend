package ma.nobti.booking.domain.event;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import ma.nobti.shared.domain.event.BaseDomainEvent;

import java.time.Instant;
import java.util.UUID;

/** Something about an appointment that one side did and the other side must hear. Names are those of that moment. */
public class AppointmentChangedEvent extends BaseDomainEvent {

    public enum Change {
        BOOKED,
        CANCELLED_BY_CLIENT,
        CANCELLED_BY_PROVIDER,
        /** Nobody did anything: it begins tomorrow. */
        DAY_REMINDER,
        /** It begins in two hours. */
        SOON_REMINDER
    }

    /**
     * @param ownerId     the user behind the business; null if there is none
     * @param clientName  null if the client gave none
     * @param serviceName null if none was chosen
     * @param timeZone    of the business
     */
    public record Details(UUID appointmentId, UUID clientId, String clientName, UUID providerId, UUID ownerId,
                          String providerName, String serviceName, Instant startTime, String timeZone) {}

    private final Change change;
    private final Details details;

    @JsonCreator
    public AppointmentChangedEvent(@JsonProperty("change") Change change, @JsonProperty("details") Details details) {
        this.change = change;
        this.details = details;
    }

    public Change change() { return change; }
    public Details details() { return details; }

    @Override
    public String eventType() { return "appointment.changed"; }
}
