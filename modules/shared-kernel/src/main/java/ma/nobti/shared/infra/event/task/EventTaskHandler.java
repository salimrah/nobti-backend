package ma.nobti.shared.infra.event.task;

import java.util.List;

/**
 * Work that must happen after a change, even if the server stops in between. Domain events of the given
 * {@link #types()} reach the handler by themselves; other payloads are added with {@link EventTasks#add}.
 * Payloads are stored as JSON.
 */
public interface EventTaskHandler<T> {

    /** Stored with each task, so it must not change while tasks are waiting. */
    String name();

    List<Class<? extends T>> types();

    /**
     * Runs in a transaction that also removes the task: database writes happen exactly once. Throw to try again.
     */
    void handle(T payload);

    /**
     * True for calls to other systems. They run without a transaction, and again if the server stops before the
     * result is recorded.
     */
    default boolean external() {
        return false;
    }
}
