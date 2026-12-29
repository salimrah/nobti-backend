package ma.nobti.activity.infra;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.AppActivityPort;
import ma.nobti.activity.domain.AppEvent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JdbcAppActivity implements AppActivityPort {

    private static final String TYPE = "app_statistics";

    /** A second try has a slightly different time when the clock of the phone is wrong. */
    private static final String INSERT = """
            insert into activity.event (event_id, name, occurred_at, source, provider_id, subject_id, session_id, props)
            select ?, ?, cast(? as timestamptz), 'app', ?, ?, ?, cast(? as jsonb)
            where not exists (select 1 from activity.event where event_id = ?
                and occurred_at between cast(? as timestamptz) - interval '1 hour' and cast(? as timestamptz) + interval '1 hour')
            on conflict (event_id, occurred_at) do nothing""";

    private final JdbcTemplate jdbc;
    private final Subjects subjects;
    private final ObjectMapper json;

    @Override
    public Optional<Boolean> permission(UUID userId) {
        return jdbc.queryForList("select granted from user_consents where user_id = ? and consent_type = ?",
                Boolean.class, userId, TYPE).stream().findFirst();
    }

    @Override
    public void savePermission(UUID userId, boolean granted, String version) {
        jdbc.update("""
                insert into user_consents (user_id, consent_type, granted, consent_version, granted_at, revoked_at)
                values (?, ?, ?, ?, now(), case when ? then null else now() end)
                on conflict (user_id, consent_type) do update set granted = excluded.granted,
                    consent_version = excluded.consent_version, revoked_at = excluded.revoked_at,
                    granted_at = case when excluded.granted then now() else user_consents.granted_at end""",
                userId, TYPE, granted, version, granted);
        if (!granted) {
            subjects.forget(userId);
        }
    }

    @Override
    public void save(UUID userId, List<AppEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        UUID subject = subjects.of(userId);
        for (AppEvent event : events) {
            Timestamp at = Timestamp.from(event.occurredAt());
            jdbc.update(INSERT, event.id(), event.name().code(), at, event.providerId(), subject, event.sessionId(),
                    toJson(event), event.id(), at, at);
        }
    }

    @Override
    public void countRefused(String name, int count) {
        jdbc.update("insert into activity.refused_event as r (day, name, count) values (current_date, ?, ?) "
                + "on conflict (day, name) do update set count = r.count + excluded.count", name, count);
    }

    private String toJson(AppEvent event) {
        try {
            return json.writeValueAsString(event.props());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
