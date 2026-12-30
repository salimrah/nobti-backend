package ma.nobti.booking.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.application.service.AppointmentOutcomeService;
import ma.nobti.booking.application.service.AppointmentReminderService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AppointmentReminderJob {

    private static final Logger log = LoggerFactory.getLogger(AppointmentReminderJob.class);

    private final AppointmentReminderService reminders;
    private final AppointmentOutcomeService outcomes;

    @Scheduled(fixedDelayString = "${appointment.reminder.poll-interval-ms:300000}")
    @SchedulerLock(name = "appointment-reminders", lockAtMostFor = "5m", lockAtLeastFor = "10s")
    public void remind() {
        int sent = reminders.remind();
        if (sent > 0) {
            log.info("Reminded clients of {} appointments", sent);
        }
    }

    @Scheduled(cron = "0 15 * * * *")
    @SchedulerLock(name = "appointment-outcomes", lockAtMostFor = "10m", lockAtLeastFor = "10s")
    public void recordUnknownOutcomes() {
        outcomes.recordUnknown();
    }
}
