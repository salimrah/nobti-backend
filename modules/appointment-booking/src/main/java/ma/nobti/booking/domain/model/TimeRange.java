package ma.nobti.booking.domain.model;

import java.time.Duration;
import java.time.Instant;

/** A period of time; the end no longer belongs to it, so two visits can follow each other directly. */
public record TimeRange(Instant start, Instant end) {

    public TimeRange {
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("A period cannot end before it starts");
        }
    }

    public static TimeRange startingAt(Instant start, Duration length) {
        return new TimeRange(start, start.plus(length));
    }

    public boolean overlaps(TimeRange other) {
        return start.isBefore(other.end) && end.isAfter(other.start);
    }

    public boolean startsAfter(Instant moment) {
        return start.isAfter(moment);
    }
}
