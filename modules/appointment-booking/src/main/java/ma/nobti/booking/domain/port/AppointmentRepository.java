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

    /** Those that begin in the period and whose client got no reminder yet. */
    List<Appointment> findForDayReminder(Instant after, Instant until);
    List<Appointment> findForSoonReminder(Instant after, Instant until);

    /** Those that ended in the period and nobody said whether the client came, the latest first. */
    List<Appointment> findUnanswered(UUID providerId, Instant endedAfter, Instant endedBefore);

    /** The same for all businesses, without those that are already marked as unknown. */
    List<Appointment> findNewlyUnknown(Instant endedBefore);

    /** 1 for the caller that may record it. */
    int claimOutcomeUnknown(UUID id, Instant now);

    /** 1 for the caller that may send it; 0 if it was sent, or the appointment is cancelled by now. */
    int claimDayReminder(UUID id, Instant now);
    int claimSoonReminder(UUID id, Instant now);
}
