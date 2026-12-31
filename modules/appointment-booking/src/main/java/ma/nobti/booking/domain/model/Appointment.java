package ma.nobti.booking.domain.model;

import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.shared.domain.exception.ErrorCode;
import java.time.Duration;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "appointment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Appointment {

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID providerId;

    private UUID serviceId;

    @Column(nullable = false)
    private Instant startTime;

    @Column(nullable = false)
    private Instant endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppointmentStatus status;

    @Column(length = 500)
    private String notes;

    /** When the client was reminded; null means not yet. */
    private Instant dayReminderAt;

    private Instant soonReminderAt;

    /** When we stopped waiting for an answer to "Did they come?". Only for statistics. */
    private Instant outcomeUnknownAt;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public Appointment(UUID userId, UUID providerId, UUID serviceId, Instant startTime, Instant endTime, String notes) {
        this.userId = userId;
        this.providerId = providerId;
        this.serviceId = serviceId;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = AppointmentStatus.PENDING;
        this.notes = notes;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void confirm() {
        if (status != AppointmentStatus.PENDING) {
            throw new IllegalStateException("Only a pending appointment can be confirmed (was " + status + ")");
        }
        this.status = AppointmentStatus.CONFIRMED;
        this.updatedAt = Instant.now();
    }

    public void complete() {
        if (status != AppointmentStatus.CONFIRMED) {
            throw new IllegalStateException("Only a confirmed appointment can be completed (was " + status + ")");
        }
        this.status = AppointmentStatus.COMPLETED;
        this.updatedAt = Instant.now();
    }

    public void cancel() {
        if (isFinished()) {
            throw new IllegalStateException("A finished appointment cannot be cancelled (was " + status + ")");
        }
        this.status = AppointmentStatus.CANCELLED;
        this.updatedAt = Instant.now();
    }

    /** The client can only cancel until some time before the start, which the business chooses. */
    public void cancelByClient(Instant now, Duration window) {
        if (now.isAfter(cancellableUntil(window))) {
            throw new ValidationException(ErrorCode.APPOINTMENT_TOO_LATE_TO_CANCEL,
                    "The cancellation window for this appointment has passed");
        }
        cancel();
    }

    /** For the client; the business can cancel longer. */
    public Instant cancellableUntil(Duration window) {
        return startTime.minus(window);
    }

    /** A business that must close can cancel at any time before the end, and the client is told. */
    public void cancelByProvider(Instant now) {
        if (!endTime.isAfter(now)) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "This appointment is already over");
        }
        cancel();
    }

    public boolean isUpcoming(Instant now) {
        return !isFinished() && startTime.isAfter(now);
    }

    public boolean occupies(TimeRange time) {
        return new TimeRange(startTime, endTime).overlaps(time);
    }

    public void markNoShow() {
        if (isFinished()) {
            throw new IllegalStateException("A finished appointment cannot be marked as no-show (was " + status + ")");
        }
        this.status = AppointmentStatus.NO_SHOW;
        this.updatedAt = Instant.now();
    }

    private boolean isFinished() {
        return status == AppointmentStatus.COMPLETED
                || status == AppointmentStatus.CANCELLED
                || status == AppointmentStatus.NO_SHOW;
    }
}
