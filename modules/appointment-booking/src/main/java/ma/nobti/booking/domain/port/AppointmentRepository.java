package ma.nobti.booking.domain.port;

import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AppointmentStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppointmentRepository {
    Appointment save(Appointment appointment);
    Optional<Appointment> findById(UUID id);
    List<Appointment> findByUserId(UUID userId);
    List<Appointment> findByProviderIdAndDateRange(UUID providerId, Instant start, Instant end);
    List<Appointment> findByUserIdAndStatus(UUID userId, AppointmentStatus status);
    List<Appointment> findByProviderIdAndStatus(UUID providerId, AppointmentStatus status);
    List<Appointment> findByProviderId(UUID providerId);
    /** Appointments that take up time in the period, also when they began before it. */
    List<Appointment> findOccupying(UUID providerId, Instant from, Instant to);
}
