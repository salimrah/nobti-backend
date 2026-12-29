package ma.nobti.shared.domain.activity;

import java.util.Arrays;
import java.util.EnumSet;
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
    APPOINTMENT_REMINDER_SENT("appointment.reminder_sent", "kind"),

    FAVORITE_ADDED("favorite.added"),
    FAVORITE_REMOVED("favorite.removed"),
    POINTS_EARNED("points.earned", "points"),
    POINTS_USED("points.used", "points", "rewardId"),
    REVIEW_WRITTEN("review.written", "stars", "length", "isChange"),
    QUESTION_ASKED("question.asked"),
    QUESTION_ANSWERED("question.answered", "minutes"),

    BUSINESS_REGISTERED("business.registered", "category"),
    BUSINESS_APPROVED("business.approved"),
    BUSINESS_REJECTED("business.rejected"),
    BUSINESS_SENT_AGAIN("business.sent_again"),
    BUSINESS_SUSPENDED("business.suspended"),
    BUSINESS_REACTIVATED("business.reactivated"),
    SERVICE_ADDED("service.added", "serviceId", "price", "minutes"),
    SERVICE_CHANGED("service.changed", "serviceId", "oldPrice", "price", "oldMinutes", "minutes"),
    SERVICE_REMOVED("service.removed", "serviceId"),
    HOURS_CHANGED("hours.changed", "old", "new"),
    SETTINGS_CHANGED("settings.changed", "old", "new"),
    STAFF_ADDED("staff.added", "staffId", "staff"),
    STAFF_REMOVED("staff.removed", "staffId", "staff"),
    PROMOTION_STARTED("promotion.started", "percent", "from", "to", "limit"),
    PROMOTION_ENDED("promotion.ended", "used"),
    ANNOUNCEMENT_PUBLISHED("announcement.published", "important"),

    ACCOUNT_CREATED("account.created"),
    ACCOUNT_DELETED("account.deleted"),
    LOGIN_DONE("login.done", "way"),
    LOGIN_FAILED("login.failed", "way"),

    // From the app, only with permission. "area" is a square of about 5 km.
    SESSION_STARTED("session.started", "appVersion", "platform", "language"),
    SESSION_ENDED("session.ended", "seconds"),
    SEARCH_DONE("search.done", "results", "category", "sort", "area"),
    SEARCH_NO_RESULT("search.no_result", "category", "area"),
    BUSINESS_VIEWED("business.viewed", "from", "place", "waitMin", "waitMax"),
    BUSINESS_LEFT("business.left_without_action", "seconds", "waitMin", "waitMax"),
    JOIN_STARTED("join.started"),
    JOIN_GIVEN_UP("join.given_up", "seconds"),
    BOOKING_STARTED("booking.started"),
    BOOKING_GIVEN_UP("booking.given_up", "step", "seconds"),
    ERROR_SHOWN("error.shown", "code", "page");

    /** What the app may send. Everything else only the backend itself can record. */
    private static final Set<ActivityName> FROM_APP = EnumSet.range(SESSION_STARTED, ERROR_SHOWN);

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

    public boolean isFromApp() {
        return FROM_APP.contains(this);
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
