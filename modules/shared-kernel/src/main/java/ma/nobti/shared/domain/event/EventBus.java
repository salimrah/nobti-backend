package ma.nobti.shared.domain.event;

public interface EventBus {

    void publish(DomainEvent event);
}
