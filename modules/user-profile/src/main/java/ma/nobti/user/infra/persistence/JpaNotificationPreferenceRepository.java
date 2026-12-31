package ma.nobti.user.infra.persistence;

import ma.nobti.user.domain.model.NotificationPreference;
import ma.nobti.user.domain.port.NotificationPreferenceRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface JpaNotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID>, NotificationPreferenceRepository {

    Optional<NotificationPreference> findByUserId(UUID userId);
}