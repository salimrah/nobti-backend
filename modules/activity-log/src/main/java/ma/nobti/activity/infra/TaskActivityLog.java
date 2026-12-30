package ma.nobti.activity.infra;

import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.infra.event.task.EventTasks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;

/** Only writes a task, so the user waits for nothing. {@link ActivityWriter} does the rest. */
@Component
public class TaskActivityLog implements ActivityLog {

    static final String HANDLER = "activity";

    private static final Logger log = LoggerFactory.getLogger(TaskActivityLog.class);

    private final EventTasks tasks;
    private final Executor executor;
    private final boolean enabled;

    public TaskActivityLog(EventTasks tasks, @Qualifier("domainEvents") Executor executor,
                           @Value("${activity.enabled:false}") boolean enabled) {
        this.tasks = tasks;
        this.executor = executor;
        this.enabled = enabled;
    }

    @Override
    public void record(ActivityEvent event) {
        if (enabled) {
            tasks.add(HANDLER, event);
        }
    }

    @Override
    public void recordAnyway(ActivityEvent event) {
        if (!enabled) {
            return;
        }
        executor.execute(() -> {
            try {
                tasks.add(HANDLER, event);
            } catch (RuntimeException e) {
                log.warn("Could not record {}: {}", event.name(), e.getMessage());
            }
        });
    }
}
