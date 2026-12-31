package ma.nobti.booking.domain.model;

import ma.nobti.shared.domain.exception.ValidationException;
import ma.nobti.shared.domain.exception.ErrorCode;
import java.util.Optional;
import java.time.ZoneId;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "availability_slot")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class AvailabilitySlot {

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(nullable = false)
    private UUID providerId;

    private Integer dayOfWeek;

    private LocalDate specificDate;

    @Column(nullable = false)
    private LocalTime startTime;

    @Column(nullable = false)
    private LocalTime endTime;

    @Column(nullable = false)
    private boolean isActive;

    @Column(nullable = false)
    private Instant createdAt;

    public AvailabilitySlot(UUID providerId, Integer dayOfWeek, LocalTime startTime, LocalTime endTime) {
        requireOrder(startTime, endTime);
        if (dayOfWeek == null || dayOfWeek < 0 || dayOfWeek > 6) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Choose a date, or a day from 0 (Sunday) to 6");
        }
        this.providerId = providerId;
        this.dayOfWeek = dayOfWeek;
        this.specificDate = null;
        this.startTime = startTime;
        this.endTime = endTime;
        this.isActive = true;
        this.createdAt = Instant.now();
    }

    public AvailabilitySlot(UUID providerId, LocalDate specificDate, LocalTime startTime, LocalTime endTime) {
        requireOrder(startTime, endTime);
        this.providerId = providerId;
        this.dayOfWeek = null;
        this.specificDate = specificDate;
        this.startTime = startTime;
        this.endTime = endTime;
        this.isActive = true;
        this.createdAt = Instant.now();
    }

    private static void requireOrder(LocalTime startTime, LocalTime endTime) {
        if (!startTime.isBefore(endTime)) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "The start time must be before the end time");
        }
    }

    /** 0 is Sunday, as in the app and the database. */
    public static int dayNumber(LocalDate date) {
        return date.getDayOfWeek().getValue() % 7;
    }

    /** These hours on that day. Empty if nothing is left of them, because the clock jumps forward. */
    public Optional<TimeRange> on(LocalDate date, ZoneId zone) {
        Instant start = date.atTime(startTime).atZone(zone).toInstant();
        // 23:59 means until midnight, which a time of day cannot say.
        Instant end = endTime.isBefore(LocalTime.of(23, 59))
                ? date.atTime(endTime).atZone(zone).toInstant()
                : date.plusDays(1).atStartOfDay(zone).toInstant();
        return end.isAfter(start) ? Optional.of(new TimeRange(start, end)) : Optional.empty();
    }

    public void deactivate() {
        this.isActive = false;
    }
}
