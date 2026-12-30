package ma.nobti.activity.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** What was true about a business at a moment. */
public interface BusinessContextPort {

    /** Null if there is no such business. */
    BusinessContext at(UUID providerId, Instant moment);

    /** For each active business, the minutes it is open during this hour. Without those that are closed. */
    Map<UUID, Integer> openMinutes(Instant hour);

    /**
     * @param staff            employees who work there now
     * @param minutesSinceOpen null while it is closed
     */
    record BusinessContext(String category, ZoneId zone, int staff, Integer minutesSinceOpen, Integer minutesToClose) {

        private static final Pattern HEALTH = Pattern.compile(
                "doctor|dentist|clinic|health|medic|physio|pharma|hospital|laborator",
                Pattern.CASE_INSENSITIVE);

        /** Which service somebody chose there would say something about their health. */
        public boolean isHealth() {
            return category != null && HEALTH.matcher(category).find();
        }
    }

    /** Where there are active businesses. */
    Set<Area> areas();
}
