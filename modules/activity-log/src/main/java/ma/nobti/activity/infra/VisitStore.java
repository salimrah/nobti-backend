package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.BusinessContextPort;
import ma.nobti.activity.domain.BusinessContextPort.BusinessContext;
import ma.nobti.activity.domain.Visit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Keeps {@code activity.visit} in step with the events. Every row can be built again from them. */
@Component
@RequiredArgsConstructor
public class VisitStore {

    private static final String UPSERT = """
            insert into activity.visit (visit_id, kind, provider_id, subject_id, category, service_id, known_at,
                started_at, local_weekday, local_minute_of_day, ahead, staff_on_duty, party_size, minutes_since_open,
                minutes_to_close, lead_minutes, promised_min, promised_max, estimator_version, outcome, waited_minutes,
                service_minutes, ended_at, quality)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            on conflict (visit_id) do update set outcome = excluded.outcome, waited_minutes = excluded.waited_minutes,
                service_minutes = excluded.service_minutes, ended_at = excluded.ended_at, quality = excluded.quality""";

    /**
     * Only what had already ended when the client joined or booked: a model must not see the future. Old visits
     * without a person keep what was known.
     */
    private static final String HISTORY = """
            update activity.visit v set
                previous_visits = case when v.subject_id is null then v.previous_visits else (select count(*) from activity.visit p where p.subject_id = v.subject_id
                    and p.provider_id = v.provider_id and p.outcome = 'COMPLETED' and p.ended_at <= v.known_at) end,
                previous_no_shows = case when v.subject_id is null then v.previous_no_shows else (select count(*) from activity.visit p where p.subject_id = v.subject_id
                    and p.provider_id = v.provider_id and p.outcome = 'NO_SHOW' and p.ended_at <= v.known_at) end,
                recent_pace_minutes = (select avg(l.service_minutes) from (select p.service_minutes
                    from activity.visit p where p.provider_id = v.provider_id and p.service_minutes is not null
                    and p.ended_at <= v.known_at and p.ended_at > v.known_at - interval '12 hours'
                    order by p.ended_at desc limit 5) l)
            where v.visit_id = any(string_to_array(?, ',')::uuid[])""";

    private static final List<String> QUALITY = List.of(
            // The break began before the button was pressed, so it is part of the service time.
            """
            update activity.visit v set quality = 'BEFORE_BREAK'
            where v.known_at >= ? and v.quality = 'OK' and v.kind = 'QUEUE' and v.service_minutes is not null
            and exists (select 1 from activity.event e where e.provider_id = v.provider_id and e.name = 'queue.paused'
                and e.occurred_at < v.ended_at
                and e.occurred_at > v.ended_at - make_interval(secs => v.service_minutes * 60))""",
            """
            update activity.visit v set quality = 'TOO_LONG'
            where v.known_at >= ? and v.quality = 'OK' and v.service_minutes > 4 * (
                select percentile_cont(0.5) within group (order by p.service_minutes) from activity.visit p
                where p.provider_id = v.provider_id and p.service_minutes is not null
                and p.ended_at between v.ended_at - interval '60 days' and v.ended_at having count(*) >= 5)""",
            """
            update activity.visit v set quality = 'TEST_BUSINESS' where v.known_at >= ?
            and v.provider_id in (select provider_id from activity.test_business)""");

    private static final int CHUNK = 500;

    private final JdbcTemplate jdbc;
    private final RecordedEvents events;
    private final BusinessContextPort businesses;

    public void refresh(Collection<UUID> visitIds) {
        if (visitIds.isEmpty()) {
            return;
        }
        events.ofVisits(visitIds).values().stream().flatMap(own -> {
            BusinessContext business = businesses.at(own.getFirst().providerId(), own.getFirst().occurredAt());
            return Visit.of(own, business == null ? null : business.category(),
                    business == null ? ZoneOffset.UTC : business.zone()).stream();
        }).forEach(this::save);
        jdbc.update(HISTORY, RecordedEvents.ids(visitIds));
    }

    /** All visits of one business, with their quality. */
    public void refreshBusiness(UUID providerId) {
        List<UUID> ids = jdbc.queryForList("select visit_id from activity.visit where provider_id = ? order by known_at",
                UUID.class, providerId);
        for (int from = 0; from < ids.size(); from += CHUNK) {
            refresh(ids.subList(from, Math.min(ids.size(), from + CHUNK)));
        }
        markQuality(Instant.EPOCH);
    }

    private void save(Visit visit) {
        jdbc.update(UPSERT, visit.id(), visit.kind(), visit.providerId(), visit.subjectId(), visit.category(),
                visit.serviceId(), Timestamp.from(visit.knownAt()), Timestamp.from(visit.startedAt()),
                visit.localWeekday(), visit.localMinuteOfDay(), visit.ahead(), visit.staff(), visit.partySize(),
                visit.minutesSinceOpen(), visit.minutesToClose(), visit.leadMinutes(), visit.promisedMin(),
                visit.promisedMax(), visit.estimator(), visit.outcome(), visit.waitedMinutes(), visit.serviceMinutes(),
                visit.endedAt() == null ? null : Timestamp.from(visit.endedAt()), visit.quality());
    }

    /** Marks rows that would teach a model something wrong. */
    public void markQuality(Instant since) {
        QUALITY.forEach(sql -> jdbc.update(sql, Timestamp.from(since)));
    }
}
