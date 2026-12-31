package ma.nobti.notification.infra.persistence;

import ma.nobti.notification.domain.model.DeliveryStatus;
import ma.nobti.notification.domain.model.NotificationChannel;
import ma.nobti.notification.domain.model.NotificationDelivery;
import ma.nobti.notification.domain.port.NotificationDeliveryRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface JpaNotificationDeliveryRepository
        extends JpaRepository<NotificationDelivery, UUID>, NotificationDeliveryRepository {

    @Override
    default NotificationDelivery saveDelivery(NotificationDelivery delivery) {
        return save(delivery);
    }

    List<NotificationDelivery> findByNotificationId(UUID notificationId);

    java.util.Optional<NotificationDelivery> findByProviderMessageId(String providerMessageId);

    @Query("select d, n.type from NotificationDelivery d join Notification n on n.id = d.notificationId " +
            "where (:status is null or d.status = :status) " +
            "and (:channel is null or d.channel = :channel) " +
            "order by d.createdAt desc")
    Page<Object[]> searchRows(@Param("status") DeliveryStatus status,
                              @Param("channel") NotificationChannel channel,
                              Pageable pageable);

    @Override
    default Page<DeliveryWithType> searchWithType(DeliveryStatus status, NotificationChannel channel,
                                                  Pageable pageable) {
        return searchRows(status, channel, pageable)
                .map(row -> new DeliveryWithType((NotificationDelivery) row[0], (String) row[1]));
    }

    @Override
    @Query("select d.channel, d.status, count(d) from NotificationDelivery d " +
            "where d.notificationId in (select n.id from Notification n where n.dedupeKey like concat(:prefix, '%')) " +
            "group by d.channel, d.status")
    List<Object[]> statsForDedupePrefix(@Param("prefix") String prefix);

    /** A delivery is SENDING and due again when the server stopped before its result was saved. */
    @Override
    @Query(value = "select * from notification_delivery " +
            "where status in ('QUEUED', 'FAILED', 'SENDING') and next_attempt_at <= :now " +
            "order by next_attempt_at limit 1 for update skip locked", nativeQuery = true)
    java.util.Optional<NotificationDelivery> lockNextDue(@Param("now") Instant now);
}
