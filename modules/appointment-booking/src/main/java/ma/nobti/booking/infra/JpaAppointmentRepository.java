package ma.nobti.booking.infra;

import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AppointmentStatus;
import ma.nobti.booking.domain.port.AppointmentRepository;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
