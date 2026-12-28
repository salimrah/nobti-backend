package ma.nobti.notification.domain.port;

import ma.nobti.notification.domain.model.NotificationSetting;

import java.util.Optional;
import java.util.UUID;

public interface NotificationSettingRepository {

    Optional<NotificationSetting> findByUserId(UUID userId);

    NotificationSetting saveSetting(NotificationSetting setting);
}
