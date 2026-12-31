package ma.nobti.notification.infra.persistence;

import ma.nobti.notification.domain.model.NotificationEvent;
import ma.nobti.notification.domain.port.NotificationEventRepository;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaNotificationEventRepository
        extends JpaRepository<NotificationEvent, Long>, NotificationEventRepository {

    @Override
    default void record(NotificationEvent event) {
        save(event);
    }
}
