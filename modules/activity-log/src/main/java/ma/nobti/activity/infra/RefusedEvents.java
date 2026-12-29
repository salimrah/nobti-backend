package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Counts names and fields that nobody knows. More than zero means that two parts do not fit together. */
@Component
@RequiredArgsConstructor
class RefusedEvents {

    private final JdbcTemplate jdbc;

    void count(String name, int count) {
        jdbc.update("insert into activity.refused_event as r (day, name, count) values (current_date, ?, ?) "
                + "on conflict (day, name) do update set count = r.count + excluded.count", name, count);
    }
}
