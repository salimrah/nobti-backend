package ma.nobti.activity.domain;

import ma.nobti.shared.domain.activity.ActivityName;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** An event as it was stored. */
public record RecordedEvent(ActivityName name, Instant occurredAt, UUID providerId, UUID subjectId, UUID visitId,
                            Map<String, Object> props) {

    public String text(String field) {
        Object value = props.get(field);
        return value == null ? null : value.toString();
    }

    public Integer whole(String field) {
        return props.get(field) instanceof Number number ? (Integer) number.intValue() : null;
    }

    public Double number(String field) {
        return props.get(field) instanceof Number number ? (Double) number.doubleValue() : null;
    }

    public boolean yes(String field) {
        return Boolean.TRUE.equals(props.get(field));
    }
}
