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

    public void save(List<ActivityEvent> events) {
        Map<UUID, UUID> subjects = new HashMap<>();
        events.stream().map(ActivityEvent::userId).filter(Objects::nonNull).distinct()
                .forEach(user -> subjects.put(user, subjectOf(user)));
        jdbc.batchUpdate(INSERT, events.stream().map(event -> new Object[]{
                event.id(), event.name().code(), Timestamp.from(event.occurredAt()), event.providerId(),
                event.userId() == null ? null : subjects.get(event.userId()), event.visitId(), toJson(propsOf(event))
        }).toList(), new int[]{java.sql.Types.OTHER, java.sql.Types.VARCHAR, java.sql.Types.TIMESTAMP,
                java.sql.Types.OTHER, java.sql.Types.OTHER, java.sql.Types.OTHER, java.sql.Types.VARCHAR});
        visits.refresh(events.stream().map(ActivityEvent::visitId).filter(Objects::nonNull).collect(Collectors.toSet()));
    }

    /** Null for an erased account, whose link must not come back. */
    private UUID subjectOf(UUID userId) {
        jdbc.update("insert into activity.subject (user_id) select id from users where id = ? and purged_at is null "
                + "on conflict do nothing", userId);
        return jdbc.queryForList("select subject_id from activity.subject where user_id = ?", UUID.class, userId)
                .stream().findFirst().orElse(null);
    }

    Map<String, Object> propsOf(ActivityEvent event) {
        Map<String, Object> props = new TreeMap<>(event.props());
        Set<String> unknown = event.name().unknown(props);
        if (!unknown.isEmpty()) {
            log.error("Left out unknown fields of {}: {}", event.name(), unknown);
            props.keySet().removeAll(unknown);
        }
        if (event.providerId() == null) {
            return props;
        }
        BusinessContext business = businesses.at(event.providerId(), event.occurredAt());
        if (business == null) {
            return props;
        }
        if (business.isHealth()) {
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
