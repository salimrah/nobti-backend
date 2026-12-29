package ma.nobti.shared.domain.activity;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/** Everything that is recorded, with its fields. A field must never hold a text that a person wrote. */
public enum ActivityName {

    // The recorder adds staff, minutesSinceOpen and minutesToClose.
    QUEUE_JOINED("queue.joined", "serviceId", "staffId", "partySize", "ahead", "promisedMin", "promisedMax",
            "estimator", "samples", "fromWaitlist", "staff", "minutesSinceOpen", "minutesToClose"),
    QUEUE_TURN_STARTED("queue.turn_started", "waitedMinutes", "serviceId", "staffId"),
    QUEUE_COMPLETED("queue.completed", "serviceMinutes", "serviceId", "staffId", "nextStarted"),
    QUEUE_ENDED_EARLY("queue.ended_early", "reason", "ahead", "minutesSinceJoin", "wasServed"),
    QUEUE_TURN_SOON("queue.turn_soon", "ahead", "minutes"),
    QUEUE_PRIORITY_CHANGED("queue.priority_changed", "from", "to"),
    QUEUE_PAUSED("queue.paused", "waiting"),
    QUEUE_RESUMED("queue.resumed", "waiting"),
    QUEUE_CLOSED("queue.closed", "waiting"),
    QUEUE_OPENED("queue.opened", "waiting"),
    QUEUE_JOIN_REFUSED("queue.join_refused", "reason", "partySize"),
    QUEUE_STATE("queue.state", "waiting", "serving", "staff"),

    WAITLIST_JOINED("waitlist.joined"),
    WAITLIST_TOLD("waitlist.told", "minutes"),
    WAITLIST_CONVERTED("waitlist.converted", "minutes", "wasTold"),
    WAITLIST_LEFT("waitlist.left", "minutes", "wasTold"),

    APPOINTMENT_BOOKED("appointment.booked", "serviceId", "startsAt", "plannedMinutes", "leadMinutes",
            "freeTimesThatDay", "staff"),
    APPOINTMENT_CONFIRMED("appointment.confirmed"),
    APPOINTMENT_COMPLETED("appointment.completed", "minutesAfterStart", "plannedMinutes", "answeredLater"),
    APPOINTMENT_CANCELLED("appointment.cancelled", "by", "hoursBefore"),
    APPOINTMENT_NO_SHOW("appointment.no_show", "dayReminder", "soonReminder", "answeredLater"),
    APPOINTMENT_OUTCOME_UNKNOWN("appointment.outcome_unknown"),
    APPOINTMENT_NO_FREE_TIME("appointment.no_free_time", "day", "serviceId", "timesThatDay"),
    APPOINTMENT_REMINDER_SENT("appointment.reminder_sent", "kind");

    private final String code;
    private final Set<String> fields;

    ActivityName(String code, String... fields) {
        this.code = code;
        this.fields = Set.of(fields);
    }

    /** As it is stored. */
    public String code() {
        return code;
    }

    public boolean allows(String field) {
        return fields.contains(field);
    }

    public Set<String> unknown(Map<String, ?> props) {
        Set<String> unknown = new TreeSet<>(props.keySet());
        unknown.removeAll(fields);
        return unknown;
    }

    public static Optional<ActivityName> of(String code) {
        return Arrays.stream(values()).filter(name -> name.code.equals(code)).findFirst();
    }
}
