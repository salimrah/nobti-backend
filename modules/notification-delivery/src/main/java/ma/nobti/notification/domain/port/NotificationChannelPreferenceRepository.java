package ma.nobti.notification.domain.port;

import ma.nobti.notification.domain.model.NotificationCategory;
import ma.nobti.notification.domain.model.NotificationChannel;
import ma.nobti.notification.domain.model.NotificationChannelPreference;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationChannelPreferenceRepository {

    List<NotificationChannelPreference> findByUserId(UUID userId);

    Optional<NotificationChannelPreference> find(UUID userId, NotificationCategory category,
                                                 NotificationChannel channel);

    NotificationChannelPreference savePreference(NotificationChannelPreference preference);
}
