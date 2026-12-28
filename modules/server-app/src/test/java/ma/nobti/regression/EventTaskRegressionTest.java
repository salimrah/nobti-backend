package ma.nobti.regression;

import ma.nobti.queue.domain.event.ClientServiceCompletedEvent;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.infra.event.task.EventTaskHandler;
import ma.nobti.shared.infra.event.task.EventTaskWorker;
import ma.nobti.shared.infra.event.task.EventTasks;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Uses its own handlers; the worker of the application ignores tasks it has no handler for. */
class EventTaskRegressionTest extends RegressionTestSupport {

    @Autowired EventTasks tasks;
    @Autowired EventBus eventBus;
    @Autowired PlatformTransactionManager transactions;

    private final String handler = "test-" + UUID.randomUUID();
    private int calls;

    record Payload(UUID value) {}

    private EventTaskWorker worker(boolean external, Consumer<Payload> work) {
        return new EventTaskWorker(List.of(new EventTaskHandler<Payload>() {
            @Override
            public String name() {
                return handler;
            }

            @Override
            public List<Class<? extends Payload>> types() {
                return List.of(Payload.class);
            }

            @Override
            public void handle(Payload payload) {
                calls++;
                work.accept(payload);
            }

            @Override
            public boolean external() {
                return external;
            }
        }), jdbc, transactions);
    }

    private long waiting() {
        return count("select count(*) from event_task where handler = ? and next_attempt_at > now()", handler);
    }

    private void makeDue() {
        jdbc.update("update event_task set next_attempt_at = now() where handler = ?", handler);
    }

    @Test
    void aFailedTaskLeavesNoTraceAndIsRepeated() {
        UUID value = UUID.randomUUID();
        // The task's own table serves as the place the handler writes to.
        EventTaskWorker worker = worker(false, payload -> {
            jdbc.update("insert into event_task (handler, type, payload) values ('written', 'x', ?)",
                    payload.value().toString());
            if (calls == 1) {
                throw new IllegalStateException("first attempt");
            }
        });
        tasks.add(handler, new Payload(value));

        worker.runDatabaseTasks();
        assertThat(count("select count(*) from event_task where payload = ?", value.toString())).isZero();
        assertThat(waiting()).isOne();

        makeDue();
        worker.runDatabaseTasks();
        worker.runDatabaseTasks();
        assertThat(count("select count(*) from event_task where payload = ?", value.toString())).isOne();
        assertThat(count("select count(*) from event_task where handler = ?", handler)).isZero();
        assertThat(calls).isEqualTo(2);
    }

    @Test
    void aCrashWhileSendingLosesNothing() {
        EventTaskWorker worker = worker(true, payload -> {
            if (calls == 1) {
                throw new OutOfMemoryError("the worker never gets to record a result");
            }
        });
        tasks.add(handler, new Payload(UUID.randomUUID()));

        assertThatThrownBy(worker::runExternalTasks).isInstanceOf(OutOfMemoryError.class);
        assertThat(waiting()).isOne();

        makeDue();
        worker.runExternalTasks();
        assertThat(count("select count(*) from event_task where handler = ?", handler)).isZero();
    }

    @Test
    void aTaskThatKeepsFailingIsGivenUpWithoutItsContent() {
        EventTaskWorker worker = worker(true, payload -> {
            throw new IllegalStateException("always");
        });
        tasks.add(handler, new Payload(UUID.randomUUID()));

        for (int i = 0; i < 12; i++) {
            jdbc.update("update event_task set next_attempt_at = now() where handler = ? and next_attempt_at is not null",
                    handler);
            worker.runExternalTasks();
        }

        assertThat(calls).isEqualTo(10);
        assertThat(count("select count(*) from event_task where handler = ? and next_attempt_at is null "
                + "and payload = '{}'", handler)).isOne();
    }

    @Test
    void aRolledBackChangeCreatesNoTask() {
        UUID client = UUID.randomUUID();

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            eventBus.publish(new ClientServiceCompletedEvent(UUID.randomUUID(), client, UUID.randomUUID(), null));
            assertThat(count("select count(*) from event_task where payload like ?", "%" + client + "%")).isEqualTo(3);
            status.setRollbackOnly();
        });

        assertThat(count("select count(*) from event_task where payload like ?", "%" + client + "%")).isZero();
    }
}
