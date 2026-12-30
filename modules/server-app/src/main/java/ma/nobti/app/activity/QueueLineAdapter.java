package ma.nobti.app.activity;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.QueueLinePort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class QueueLineAdapter implements QueueLinePort {

    private final JdbcTemplate jdbc;

    @Override
    public List<InLine> inLine() {
        return jdbc.query("""
                select m.id, q.provider_id, m.created_at from queue_member m join queue q on q.id = m.queue_id
                where m.status in ('WAITING', 'NOTIFIED', 'ACTIVE')""",
                (row, i) -> new InLine(row.getObject("id", UUID.class), row.getObject("provider_id", UUID.class),
                        row.getTimestamp("created_at").toInstant()));
    }
}
