package ma.nobti.booking.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Records what happens to appointments. Never the notes. */
@Component
@RequiredArgsConstructor
public class AppointmentActivity {

    enum CancelledBy { CLIENT, BUSINESS, ACCOUNT_DELETED, BUSINESS_CLOSED }

    private final ActivityLog activity;
    private final Clock clock;

    void booked(Appointment one, long freeTimesThatDay) {
        activity.record(of(ActivityName.APPOINTMENT_BOOKED, one)
                .with("serviceId", one.getServiceId())
                .with("startsAt", one.getStartTime())
                .with("plannedMinutes", plannedMinutes(one))
                .with("leadMinutes", Duration.between(clock.instant(), one.getStartTime()).toMinutes())
                .with("freeTimesThatDay", freeTimesThatDay));
    }

    void confirmed(Appointment one) {
        activity.record(of(ActivityName.APPOINTMENT_CONFIRMED, one));
    }

    /** @param answeredLater from the question at the end of the day, so the time says nothing about the length */
    void completed(Appointment one, boolean answeredLater) {
        activity.record(of(ActivityName.APPOINTMENT_COMPLETED, one)
                .with("plannedMinutes", plannedMinutes(one))
                .with("minutesAfterStart", answeredLater ? null
                        : Duration.between(one.getStartTime(), clock.instant()).toMinutes())
                .with("answeredLater", answeredLater));
    }

    void cancelled(Appointment one, CancelledBy by) {
        activity.record(of(ActivityName.APPOINTMENT_CANCELLED, one)
                .with("by", by)
                .with("hoursBefore", Math.round(Duration.between(clock.instant(), one.getStartTime()).toMinutes() / 6.0) / 10.0));
    }

    void noShow(Appointment one, boolean answeredLater) {
        activity.record(of(ActivityName.APPOINTMENT_NO_SHOW, one)
                .with("dayReminder", one.getDayReminderAt() != null)
                .with("soonReminder", one.getSoonReminderAt() != null)
                .with("answeredLater", answeredLater));
    }

    void outcomeUnknown(Appointment one) {
        activity.record(of(ActivityName.APPOINTMENT_OUTCOME_UNKNOWN, one));
    }

    void reminderSent(Appointment one, String kind) {
        activity.record(of(ActivityName.APPOINTMENT_REMINDER_SENT, one).with("kind", kind));
    }

    /** Somebody looked at a day on which every time is taken. */
    void noFreeTime(UUID providerId, LocalDate day, UUID serviceId, int timesThatDay) {
        activity.recordAnyway(ActivityEvent.of(ActivityName.APPOINTMENT_NO_FREE_TIME, providerId, null, null)
                .with("day", day).with("serviceId", serviceId).with("timesThatDay", timesThatDay));
    }

    private static long plannedMinutes(Appointment one) {
        return Duration.between(one.getStartTime(), one.getEndTime()).toMinutes();
    }

    private ActivityEvent of(ActivityName name, Appointment one) {
        Instant now = clock.instant();
        ActivityEvent event = ActivityEvent.of(name, one.getProviderId(), one.getUserId(), one.getId());
        return new ActivityEvent(event.id(), name, now, event.providerId(), event.userId(), event.visitId(), event.props());
    }
}
