package ma.nobti.activity.infra;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** The random numbers that stand for people. */
@Component
@RequiredArgsConstructor
public class Subjects {

    private final JdbcTemplate jdbc;

    /** Null for an erased account, whose link must not come back. */
    public UUID of(UUID userId) {
        jdbc.update("insert into activity.subject (user_id) select id from users where id = ? and purged_at is null "
                + "on conflict do nothing", userId);
        return jdbc.queryForList("select subject_id from activity.subject where user_id = ?", UUID.class, userId)
                .stream().findFirst().orElse(null);
    }

    /** What was recorded so far belongs to nobody from now on. */
    public void forget(UUID userId) {
        jdbc.update("delete from activity.subject where user_id = ?", userId);
    }
}
