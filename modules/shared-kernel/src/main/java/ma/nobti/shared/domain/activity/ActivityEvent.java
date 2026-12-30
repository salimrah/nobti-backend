package ma.nobti.shared.domain.activity;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One thing that happened.
 *
 * @param providerId the business, or null
 * @param userId     the client, or null. Replaced by a random number before it is stored
 * @param visitId    connects the events of one visit: the id of the queue member or of the appointment
 * @param props      only the fields that {@link ActivityName} allows; empty values are left out
 */
public record ActivityEvent(UUID id, ActivityName name, Instant occurredAt, UUID providerId, UUID userId,
                            UUID visitId, Map<String, Object> props) {

    public ActivityEvent {
        // Tests run with assertions, production does not: there the recorder leaves unknown fields out.
        assert name.unknown(props).isEmpty() : name + " does not have the fields " + name.unknown(props);
    }

    public static ActivityEvent of(ActivityName name, UUID providerId, UUID userId, UUID visitId) {
        return new ActivityEvent(UUID.randomUUID(), name, Instant.now(), providerId, userId, visitId, Map.of());
    }

    /** A copy with one more field. */
    public ActivityEvent with(String field, Object value) {
        if (value == null) {
            return this;
        }
        Map<String, Object> more = new LinkedHashMap<>(props);
        more.put(field, value instanceof Number || value instanceof Boolean || value instanceof Map<?, ?>
                ? value : value.toString());
        return new ActivityEvent(id, name, occurredAt, providerId, userId, visitId, more);
    }
}
