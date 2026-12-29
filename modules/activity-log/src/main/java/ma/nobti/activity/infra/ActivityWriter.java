package ma.nobti.activity.infra;

import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.infra.event.task.EventTasks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Moves the waiting events into {@code activity.event}. It has a loop of its own and takes many at once, so that
 * messages to people never wait behind statistics. Several instances can run at the same time.
 */
@Component
public class ActivityWriter {

    private static final Logger log = LoggerFactory.getLogger(ActivityWriter.class);

    static final int BATCH = 200;
    /** One attempt an hour, so about two days. */
    static final int MAX_ATTEMPTS = 48;
    private static final Duration MAX_RUN = Duration.ofSeconds(10);

    private static final String DUE = "select id, payload, attempts from event_task where next_attempt_at <= now() "
            + "and handler = '" + TaskActivityLog.HANDLER + "' order by created_at limit ? for update skip locked";

    private final JdbcTemplate jdbc;
    private final ActivityEventStore store;
    private final TransactionTemplate transaction;

    public ActivityWriter(JdbcTemplate jdbc, ActivityEventStore store, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.store = store;
        this.transaction = new TransactionTemplate(transactions);
    }

    private record Task(UUID id, String payload, int attempts) {}

    @Scheduled(fixedDelayString = "${activity.poll-interval-ms:1000}")
    public void write() {
        Instant end = Instant.now().plus(MAX_RUN);
        int size = BATCH;
        int written;
        do {
            try {
                written = writeNext(size);
            } catch (RuntimeException e) {
                if (size == 1) {
                    throw e;
                }
                // One bad event must not hold up the others: find it by going one by one.
                log.warn("Writing {} events together failed, trying one by one: {}", size, e.getMessage());
                size = 1;
                written = 1;
            }
        } while (written > 0 && Instant.now().isBefore(end));
    }

    private int writeNext(int size) {
        Task[] single = new Task[1];
        try {
            Integer count = transaction.execute(status -> {
                List<Task> tasks = jdbc.query(DUE, (row, i) -> new Task(row.getObject("id", UUID.class),
                        row.getString("payload"), row.getInt("attempts")), size);
                if (size == 1 && !tasks.isEmpty()) {
                    single[0] = tasks.getFirst();
                }
                store.save(tasks.stream().map(task -> EventTasks.fromJson(task.payload(), ActivityEvent.class)).toList());
                jdbc.batchUpdate("delete from event_task where id = ?",
                        tasks.stream().map(task -> new Object[]{task.id()}).toList());
                return tasks.size();
            });
            return count == null ? 0 : count;
        } catch (RuntimeException e) {
            if (single[0] == null) {
                throw e;
            }
            recordFailure(single[0], e);
            return 1;
        }
    }

    private void recordFailure(Task task, RuntimeException e) {
        String error = e.getClass().getSimpleName() + ": " + e.getMessage();
        error = error.substring(0, Math.min(500, error.length()));
        if (task.attempts() + 1 >= MAX_ATTEMPTS) {
            log.error("Activity event {} could not be stored, giving up: {}", task.id(), error);
            jdbc.update("update event_task set next_attempt_at = null, last_error = ?, payload = '{}' where id = ?",
                    error, task.id());
            return;
        }
        log.warn("Activity event {} could not be stored: {}", task.id(), error);
        jdbc.update("update event_task set attempts = attempts + 1, next_attempt_at = now() + interval '1 hour', "
                + "last_error = ? where id = ?", error, task.id());
    }
}
