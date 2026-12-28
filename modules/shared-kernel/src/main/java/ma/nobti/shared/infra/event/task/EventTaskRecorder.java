package ma.nobti.shared.infra.event.task;

import lombok.RequiredArgsConstructor;
import ma.nobti.shared.domain.event.DomainEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/** Stores one task per handler, in the transaction that publishes the event. */
@Component
@RequiredArgsConstructor
class EventTaskRecorder {

    private final List<EventTaskHandler<?>> handlers;
    private final EventTasks tasks;

    @EventListener
    public void on(DomainEvent event) {
        handlers.stream()
                .filter(handler -> handler.types().contains(event.getClass()))
                .forEach(handler -> tasks.add(handler.name(), event));
    }
}
