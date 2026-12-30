package ma.nobti.activity.domain;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;

/** Asked every night, because bad data is worse than little data. */
public enum QualityCheck {

    /** The worst hour of yesterday in percent of the same hour a week before. */
    EVENTS_AGAINST_LAST_WEEK(50, true),
    /** Percent of ended visits of which we know how they ended. */
    KNOWN_RESULTS(90, true),
    /** Businesses where joined is not completed + ended early + still waiting. */
    BUSINESSES_THAT_DO_NOT_ADD_UP(0, false),
    /** Events with a name or field that the backend does not know. */
    REFUSED_EVENTS(0, false),
    /** Seconds between happening and being stored, for 95 of 100 events of the backend. */
    SECONDS_TO_STORE(10, false),
    /** Past days that are not confirmed, and days of the next two months that are missing. */
    CALENDAR_DAYS_TO_FILL(0, false);

    /** Fewer events in an hour say nothing. */
    private static final int ENOUGH = 20;

    private final double limit;
    private final boolean higherIsBetter;

    QualityCheck(double limit, boolean higherIsBetter) {
        this.limit = limit;
        this.higherIsBetter = higherIsBetter;
    }

    public double limit() {
        return limit;
    }

    public boolean higherIsBetter() {
        return higherIsBetter;
    }

    /** @param value null when there was too little to say anything, which is no failure */
    public boolean fails(Double value) {
        if (value == null) {
            return false;
        }
        return switch (this) {
            // "Half or less" is an alarm.
            case EVENTS_AGAINST_LAST_WEEK -> value <= limit;
            default -> higherIsBetter ? value < limit : value > limit;
        };
    }

    /** By the hour of the day. Null when there was not enough a week before. */
    public static Double againstLastWeek(Map<Integer, Integer> yesterday, Map<Integer, Integer> weekBefore) {
        OptionalDouble worst = weekBefore.entrySet().stream().filter(hour -> hour.getValue() >= ENOUGH)
                .mapToDouble(hour -> 100.0 * yesterday.getOrDefault(hour.getKey(), 0) / hour.getValue()).min();
        int allBefore = sum(weekBefore);
        if (worst.isPresent()) {
            return worst.getAsDouble();
        }
        return allBefore < ENOUGH ? null : 100.0 * sum(yesterday) / allBefore;
    }

    public static Double share(int known, int all) {
        return all < ENOUGH ? null : 100.0 * known / all;
    }

    /**
     * Each visit is a visit id with its business.
     *
     * @param open   without an end in our table
     * @param inLine still in the line of the business
     */
    public static int businessesThatDoNotAddUp(Map<UUID, UUID> open, Map<UUID, UUID> inLine) {
        Set<UUID> businesses = new HashSet<>(onlyIn(open, inLine));
        businesses.addAll(onlyIn(inLine, open));
        return businesses.size();
    }

    private static Collection<UUID> onlyIn(Map<UUID, UUID> visits, Map<UUID, UUID> others) {
        Map<UUID, UUID> rest = new HashMap<>(visits);
        rest.keySet().removeAll(others.keySet());
        return rest.values();
    }

    private static int sum(Map<Integer, Integer> hours) {
        return hours.values().stream().mapToInt(Integer::intValue).sum();
    }
}
