package ma.nobti.provider.domain.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.stream.IntStream;

/** The opening hours of one provider, all days of the week. */
public record OpeningWeek(Collection<BusinessHours> days) {

    /** @param now in the zone of the provider */
    public boolean isOpen(ZonedDateTime now) {
        return days.stream().anyMatch(day ->
                day.getDayOfWeek() == now.getDayOfWeek().getValue() && day.isOpenNow(now.toLocalTime()));
    }

    /** When it opens next; null while it is open, or if it never opens. */
    public Instant nextOpening(ZonedDateTime now) {
        if (isOpen(now)) {
            return null;
        }
        return IntStream.rangeClosed(0, 7)
                .mapToObj(now.toLocalDate()::plusDays)
                .flatMap(date -> days.stream().filter(day -> opensOn(day, date))
                        .map(day -> date.atTime(day.getOpensAt()).atZone(now.getZone()).toInstant()))
                .filter(opening -> opening.isAfter(now.toInstant()))
                .min(Instant::compareTo)
                .orElse(null);
    }

    private static boolean opensOn(BusinessHours day, LocalDate date) {
        return !day.isClosed() && day.getOpensAt() != null && day.getClosesAt() != null
                && day.getDayOfWeek() == date.getDayOfWeek().getValue();
    }
}
