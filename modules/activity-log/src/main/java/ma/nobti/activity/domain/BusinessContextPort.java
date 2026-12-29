package ma.nobti.activity.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/** What was true about a business at a moment. */
public interface BusinessContextPort {

    /** Null if there is no such business. */
    BusinessContext at(UUID providerId, Instant moment);

    /**
     * @param staff            employees who work there now
     * @param minutesSinceOpen null while it is closed
     */
    record BusinessContext(String category, ZoneId zone, int staff, Integer minutesSinceOpen, Integer minutesToClose) {

        private static final java.util.regex.Pattern HEALTH = java.util.regex.Pattern.compile(
                "doctor|dentist|clinic|health|medic|physio|pharma|hospital|laborator",
                java.util.regex.Pattern.CASE_INSENSITIVE);

        /** Which service somebody chose there would say something about their health. */
        public boolean isHealth() {
            return category != null && HEALTH.matcher(category).find();
        }
    }
}
