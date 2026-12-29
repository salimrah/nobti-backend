package ma.nobti.activity.infra;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.BusinessContextPort;
import ma.nobti.activity.domain.BusinessContextPort.BusinessContext;
import ma.nobti.shared.domain.activity.ActivityEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/** Writes events with a random number instead of the person. */
@Component
@RequiredArgsConstructor
public class ActivityEventStore {

    private static final Logger log = LoggerFactory.getLogger(ActivityEventStore.class);

    private static final String INSERT = """
            insert into activity.event (event_id, name, occurred_at, source, provider_id, subject_id, visit_id, props)
            values (?, ?, ?, 'server', ?, ?, ?, ?::jsonb) on conflict (event_id, occurred_at) do nothing""";

    private static final Set<String> HIDDEN_FOR_HEALTH = Set.of("serviceId", "staffId");

    private final JdbcTemplate jdbc;
    private final BusinessContextPort businesses;
    private final ObjectMapper json;
    private final VisitStore visits;
    private final Subjects subjects;
    private final RefusedEvents refused;

    public void save(List<ActivityEvent> events) {
        Map<UUID, UUID> people = new HashMap<>();
        events.stream().map(ActivityEvent::userId).filter(Objects::nonNull).distinct()
                .forEach(user -> people.put(user, subjects.of(user)));
        jdbc.batchUpdate(INSERT, events.stream().map(event -> new Object[]{
                event.id(), event.name().code(), Timestamp.from(event.occurredAt()), event.providerId(),
                event.userId() == null ? null : people.get(event.userId()), event.visitId(), toJson(propsOf(event))
        }).toList(), new int[]{java.sql.Types.OTHER, java.sql.Types.VARCHAR, java.sql.Types.TIMESTAMP,
                java.sql.Types.OTHER, java.sql.Types.OTHER, java.sql.Types.OTHER, java.sql.Types.VARCHAR});
        visits.refresh(events.stream().map(ActivityEvent::visitId).filter(Objects::nonNull).collect(Collectors.toSet()));
    }

    Map<String, Object> propsOf(ActivityEvent event) {
        Map<String, Object> props = new TreeMap<>(event.props());
        Set<String> unknown = event.name().unknown(props);
        if (!unknown.isEmpty()) {
            log.error("Left out unknown fields of {}: {}", event.name(), unknown);
            refused.count(event.name().code(), 1);
            props.keySet().removeAll(unknown);
        }
        if (event.providerId() == null) {
            return props;
        }
        BusinessContext business = businesses.at(event.providerId(), event.occurredAt());
        if (business == null) {
            return props;
        }
        // Only when it is about a person: the price list of a clinic is no secret.
        if (business.isHealth() && event.userId() != null) {
            props.keySet().removeAll(HIDDEN_FOR_HEALTH);
        }
        add(event, props, "staff", business.staff());
        add(event, props, "minutesSinceOpen", business.minutesSinceOpen());
        add(event, props, "minutesToClose", business.minutesToClose());
        return props;
    }

    private static void add(ActivityEvent event, Map<String, Object> props, String field, Object value) {
        if (value != null && event.name().allows(field)) {
            props.putIfAbsent(field, value);
        }
    }

    private String toJson(Map<String, Object> props) {
        try {
            return json.writeValueAsString(props);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
