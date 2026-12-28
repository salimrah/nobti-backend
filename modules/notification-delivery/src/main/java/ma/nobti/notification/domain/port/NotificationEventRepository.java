package ma.nobti.notification.domain.port;

import ma.nobti.notification.domain.model.NotificationEvent;

public interface NotificationEventRepository {

    void record(NotificationEvent event);
}
