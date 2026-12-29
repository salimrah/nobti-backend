package ma.nobti.activity.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** @param since the first event, or null */
public record DataOverview(boolean recording, long events, long eventsLastDay, long visits, Instant since,
                           List<Check> checks, List<UUID> testBusinesses) {

    /** @param value null when there was too little to say anything */
    public record Check(LocalDate day, String name, Double value, double limit, boolean higherIsBetter, boolean failed) {}
}
