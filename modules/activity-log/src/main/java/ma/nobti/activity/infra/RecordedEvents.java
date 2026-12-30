package ma.nobti.activity.infra;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.RecordedEvent;
import ma.nobti.shared.domain.activity.ActivityName;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/** Reads what was recorded. Skips names that this version does not know. */
@Component
@RequiredArgsConstructor
class RecordedEvents {

    private static final String SELECT =
            "select name, occurred_at, provider_id, subject_id, visit_id, props::text as props from activity.event where ";
    private static final String STATUS_NAMES = "name in ('queue.paused', 'queue.resumed', 'queue.closed', 'queue.opened')";

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    Map<UUID, List<RecordedEvent>> ofVisits(Collection<UUID> visits) {
        return find("visit_id = any(string_to_array(?, ',')::uuid[])", ids(visits)).stream()
                .collect(Collectors.groupingBy(RecordedEvent::visitId));
    }

    List<RecordedEvent> statusChanges(UUID providerId, Instant from, Instant to) {
        return find("provider_id = ? and " + STATUS_NAMES + " and occurred_at >= ? and occurred_at < ? "
                + "order by occurred_at, id", providerId, Timestamp.from(from), Timestamp.from(to));
    }

    ActivityName lastStatusBefore(UUID providerId, Instant moment) {
        return find("provider_id = ? and " + STATUS_NAMES + " and occurred_at < ? order by occurred_at desc, id desc limit 1",
                providerId, Timestamp.from(moment)).stream().findFirst().map(RecordedEvent::name).orElse(null);
    }

    static String ids(Collection<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    private List<RecordedEvent> find(String where, Object... args) {
        return jdbc.query(SELECT + where, (row, i) -> ActivityName.of(row.getString("name"))
                .map(name -> {
                    try {
                        return new RecordedEvent(name, row.getTimestamp("occurred_at").toInstant(),
                                row.getObject("provider_id", UUID.class), row.getObject("subject_id", UUID.class),
                                row.getObject("visit_id", UUID.class), props(row.getString("props")));
                    } catch (java.sql.SQLException e) {
                        throw new IllegalStateException(e);
                    }
                }).orElse(null), args).stream().filter(Objects::nonNull).toList();
    }

    private Map<String, Object> props(String text) {
        try {
            return json.readValue(text, new TypeReference<>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
