package ma.nobti.shared.infra.event.task;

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
import java.util.function.BooleanSupplier;

/**
 * Works through {@code event_task}. Several instances can run at once, because a claimed row is skipped by the
 * others. Database work and calls to other systems have separate loops: a slow email provider must not delay
 * the rest.
 */
@Component
public class EventTaskWorker {

    private static final Logger log = LoggerFactory.getLogger(EventTaskWorker.class);

    static final int MAX_ATTEMPTS = 10;
    /** One run ends after this time, so that a shutdown does not have to wait for a long backlog. */
    private static final Duration MAX_RUN = Duration.ofSeconds(10);

    /** Only tasks this version has a handler for. */
    private static final String NEXT_DUE = "select id from event_task where next_attempt_at <= now() "
            + "and handler = any(string_to_array(?, ',')) order by created_at limit 1 for update skip locked";

    private final List<EventTaskHandler<?>> handlers;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public EventTaskWorker(List<EventTaskHandler<?>> handlers, JdbcTemplate jdbc,
                           PlatformTransactionManager transactionManager) {
        this.handlers = handlers;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelayString = "${event.tasks.poll-interval-ms:1000}")
    public void runDatabaseTasks() {
        repeat(this::runNextDatabaseTask);
    }

    @Scheduled(fixedDelayString = "${event.tasks.poll-interval-ms:1000}")
    public void runExternalTasks() {
        repeat(this::runNextExternalTask);
    }

    @Scheduled(cron = "0 20 4 * * *")
    public void deleteOldFailures() {
        jdbc.update("delete from event_task where next_attempt_at is null and created_at < now() - interval '30 days'");
    }

    private static void repeat(BooleanSupplier runNext) {
        Instant end = Instant.now().plus(MAX_RUN);
        while (runNext.getAsBoolean() && Instant.now().isBefore(end)) {
            // Continue with the next task.
        }
    }

    /** The row stays locked while the handler runs, and is deleted in the same transaction. */
    private boolean runNextDatabaseTask() {
        Task[] claimed = new Task[1];
        try {
            transaction.executeWithoutResult(status -> {
                claimed[0] = claim(false, "update event_task set attempts = attempts + 1");
                if (claimed[0] != null) {
                    run(claimed[0]);
                    delete(claimed[0]);
                }
            });
        } catch (Exception e) {
            if (claimed[0] == null) {
                throw e;
            }
            // The increment was rolled back along with the handler's work.
            jdbc.update("update event_task set attempts = attempts + 1 where id = ?", claimed[0].id());
            recordFailure(claimed[0], e);
        }
        return claimed[0] != null;
    }

    /** No transaction during the call. If the server stops meanwhile, the task is due again after two minutes. */
    private boolean runNextExternalTask() {
        Task task = transaction.execute(status -> claim(true,
                "update event_task set attempts = attempts + 1, next_attempt_at = now() + interval '2 minutes'"));
        if (task == null) {
            return false;
        }
        try {
            run(task);
            delete(task);
        } catch (Exception e) {
            recordFailure(task, e);
        }
        return true;
    }

    private Task claim(boolean external, String update) {
        String names = String.join(",", handlers.stream()
                .filter(handler -> handler.external() == external).map(EventTaskHandler::name).toList());
        return jdbc.query(update + " where id = (" + NEXT_DUE + ") returning id, handler, type, payload, attempts",
                (row, i) -> new Task(row.getObject("id", UUID.class), row.getString("handler"),
                        row.getString("type"), row.getString("payload"), row.getInt("attempts")),
                names).stream().findFirst().orElse(null);
    }

    private void run(Task task) {
        EventTaskHandler<?> handler = handlers.stream()
                .filter(candidate -> candidate.name().equals(task.handler())).findFirst().orElseThrow();
        handle(handler, task);
    }

    private static <T> void handle(EventTaskHandler<T> handler, Task task) {
        Class<? extends T> type = handler.types().stream()
                .filter(candidate -> candidate.getSimpleName().equals(task.type())).findFirst()
                .orElseThrow(() -> new IllegalStateException(handler.name() + " does not take " + task.type()));
        handler.handle(EventTasks.fromJson(task.payload(), type));
    }

    private void delete(Task task) {
        jdbc.update("delete from event_task where id = ?", task.id());
    }

    private void recordFailure(Task task, Exception e) {
        String error = e.getClass().getSimpleName() + ": " + e.getMessage();
        error = error.substring(0, Math.min(500, error.length()));
        if (task.attempts() >= MAX_ATTEMPTS) {
            log.error("Task {} ({}) failed {} times, giving up: {}", task.id(), task.handler(), task.attempts(), error);
            // Emails can contain codes, so their text is not kept.
            jdbc.update("update event_task set next_attempt_at = null, last_error = ?, payload = '{}' where id = ?",
                    error, task.id());
            return;
        }
        long waitSeconds = Math.min(600, 5L << task.attempts());
        log.warn("Task {} ({}) failed, next attempt in {} s: {}", task.id(), task.handler(), waitSeconds, error);
        jdbc.update("update event_task set next_attempt_at = now() + make_interval(secs => ?), last_error = ? where id = ?",
                waitSeconds, error, task.id());
    }

    private record Task(UUID id, String handler, String type, String payload, int attempts) {}
}
