package ma.nobti.booking.infra;

import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AppointmentStatus;
import ma.nobti.booking.domain.port.AppointmentRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface JpaAppointmentRepository extends JpaRepository<Appointment, UUID>, AppointmentRepository {

    List<Appointment> findByUserIdOrderByStartTimeAsc(UUID userId);

    @Query("SELECT a FROM Appointment a WHERE a.providerId = :pid AND a.startTime >= :start AND a.startTime < :end ORDER BY a.startTime")
    List<Appointment> findByProviderIdAndDateRange(@Param("pid") UUID providerId, @Param("start") Instant start, @Param("end") Instant end);

    List<Appointment> findByUserIdAndStatus(UUID userId, AppointmentStatus status);

    List<Appointment> findByProviderIdAndStatus(UUID providerId, AppointmentStatus status);

    List<Appointment> findByProviderIdOrderByStartTimeAsc(UUID providerId);

    @Query("SELECT a FROM Appointment a WHERE a.providerId = :pid AND a.status <> 'CANCELLED' AND a.startTime < :to AND a.endTime > :from")
    List<Appointment> findOccupying(@Param("pid") UUID providerId, @Param("from") Instant from, @Param("to") Instant to);

    @Override
    @Query("SELECT a FROM Appointment a WHERE a.dayReminderAt IS NULL AND a.status IN ('PENDING', 'CONFIRMED') "
            + "AND a.startTime > :after AND a.startTime <= :until ORDER BY a.startTime")
    List<Appointment> findForDayReminder(@Param("after") Instant after, @Param("until") Instant until);

    @Override
    @Modifying
    @Query("UPDATE Appointment a SET a.dayReminderAt = :now WHERE a.id = :id AND a.dayReminderAt IS NULL "
            + "AND a.status IN ('PENDING', 'CONFIRMED')")
    int claimDayReminder(@Param("id") UUID id, @Param("now") Instant now);

    @Override
    @Query("SELECT a FROM Appointment a WHERE a.soonReminderAt IS NULL AND a.status IN ('PENDING', 'CONFIRMED') "
            + "AND a.startTime > :after AND a.startTime <= :until ORDER BY a.startTime")
    List<Appointment> findForSoonReminder(@Param("after") Instant after, @Param("until") Instant until);

    @Override
    @Modifying
    @Query("UPDATE Appointment a SET a.soonReminderAt = :now WHERE a.id = :id AND a.soonReminderAt IS NULL "
            + "AND a.status IN ('PENDING', 'CONFIRMED')")
    int claimSoonReminder(@Param("id") UUID id, @Param("now") Instant now);

    @Override
    @Query("SELECT a FROM Appointment a WHERE a.providerId = :pid AND a.status = 'CONFIRMED' "
            + "AND a.endTime > :after AND a.endTime <= :before ORDER BY a.startTime DESC LIMIT 50")
    List<Appointment> findUnanswered(@Param("pid") UUID providerId, @Param("after") Instant endedAfter,
                                     @Param("before") Instant endedBefore);

    @Override
    @Query("SELECT a FROM Appointment a WHERE a.outcomeUnknownAt IS NULL AND a.status = 'CONFIRMED' "
            + "AND a.endTime <= :before ORDER BY a.endTime LIMIT 1000")
    List<Appointment> findNewlyUnknown(@Param("before") Instant endedBefore);

    @Override
    @Modifying
    @Query("UPDATE Appointment a SET a.outcomeUnknownAt = :now WHERE a.id = :id AND a.outcomeUnknownAt IS NULL "
            + "AND a.status = 'CONFIRMED'")
    int claimOutcomeUnknown(@Param("id") UUID id, @Param("now") Instant now);
}
