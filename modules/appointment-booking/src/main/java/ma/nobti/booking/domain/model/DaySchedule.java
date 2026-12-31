package ma.nobti.booking.domain.model;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * The times of one day at which a visit of a certain length can start, and which of them are taken.
 *
 * @param times every time that fits into the opening hours, whether it is still free or not
 */
public record DaySchedule(List<TimeRange> times, List<Appointment> booked) {

    /** A visit without a chosen service takes this long. Bookable times start at this interval. */
    public static final Duration STEP = Duration.ofMinutes(30);

    public DaySchedule {
        times = List.copyOf(times);
        booked = List.copyOf(booked);
    }

    /** @param zone the zone of the business, because its opening hours are times on its clock */
    public static DaySchedule of(LocalDate date, ZoneId zone, Collection<AvailabilitySlot> availability,
                                 Duration visitLength) {
        List<TimeRange> times = new ArrayList<>();
        for (TimeRange open : openPeriods(date, zone, availability)) {
            TimeRange visit = TimeRange.startingAt(open.start(), visitLength);
            while (!visit.end().isAfter(open.end())) {
                times.add(visit);
                visit = TimeRange.startingAt(visit.start().plus(STEP), visitLength);
            }
        }
        return new DaySchedule(times, List.of());
    }

    /** Periods that touch or overlap count as one, so a visit can run across them. */
    private static List<TimeRange> openPeriods(LocalDate date, ZoneId zone, Collection<AvailabilitySlot> availability) {
        List<TimeRange> periods = availability.stream()
                .filter(AvailabilitySlot::isActive)
                .flatMap(slot -> slot.on(date, zone).stream())
                .sorted(Comparator.comparing(TimeRange::start))
                .toList();

        Deque<TimeRange> merged = new ArrayDeque<>();
        for (TimeRange period : periods) {
            TimeRange last = merged.peekLast();
            if (last == null || period.startsAfter(last.end())) {
                merged.addLast(period);
            } else if (period.end().isAfter(last.end())) {
                merged.removeLast();
                merged.addLast(new TimeRange(last.start(), period.end()));
            }
        }
        return List.copyOf(merged);
    }

    public DaySchedule withBooked(List<Appointment> appointments) {
        return new DaySchedule(times, appointments);
    }

    /** From the start of the first time to the end of the last one; empty if the business is closed. */
    public Optional<TimeRange> span() {
        return times.isEmpty() ? Optional.empty()
                : Optional.of(new TimeRange(times.getFirst().start(), times.getLast().end()));
    }

    public Optional<TimeRange> startingAt(Instant start) {
        return times.stream().filter(time -> time.start().equals(start)).findFirst();
    }

    public boolean isFree(TimeRange time) {
        return booked.stream().noneMatch(appointment -> appointment.occupies(time));
    }

    public boolean isBookable(TimeRange time, Instant now) {
        return time.startsAfter(now) && isFree(time);
    }

    public long countBookable(Instant now) {
        return times.stream().filter(time -> isBookable(time, now)).count();
    }

    /** There are times to come, but all of them are taken. */
    public boolean isFullyBooked(Instant now) {
        return !times.isEmpty() && times.getLast().startsAfter(now) && countBookable(now) == 0;
    }
}
