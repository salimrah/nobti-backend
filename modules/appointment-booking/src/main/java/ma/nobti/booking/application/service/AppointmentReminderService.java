package ma.nobti.booking.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.domain.event.AppointmentChangedEvent.Change;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.port.AppointmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Reminds clients a day and two hours before their appointment, each once. Whoever booked shortly before
 * that moment still knows it, and gets no reminder.
 */
@Service
@RequiredArgsConstructor
public class AppointmentReminderService {

    static final Duration DAY = Duration.ofHours(24);
    static final Duration SOON = Duration.ofHours(2);
    /** After a break of the server, a reminder this close to the start comes no more. */
    private static final Duration DAY_AT_LEAST = Duration.ofHours(6);
    private static final Duration SOON_AT_LEAST = Duration.ofMinutes(20);
    private static final Duration JUST_BOOKED = Duration.ofHours(3);

    private final AppointmentRepository appointments;
    private final AppointmentAnnouncer announcer;
    private final AppointmentActivity activity;
    private final Clock clock;

    @Transactional
    public int remind() {
        Instant now = clock.instant();
        List<Appointment> day = appointments.findForDayReminder(now.plus(DAY_AT_LEAST), now.plus(DAY)).stream()
                .filter(one -> isWorthIt(one, DAY))
                .filter(one -> appointments.claimDayReminder(one.getId(), now) == 1)
                .toList();
        List<Appointment> soon = appointments.findForSoonReminder(now.plus(SOON_AT_LEAST), now.plus(SOON)).stream()
                .filter(one -> isWorthIt(one, SOON))
                .filter(one -> appointments.claimSoonReminder(one.getId(), now) == 1)
                .toList();
        announcer.announce(Change.DAY_REMINDER, day);
        announcer.announce(Change.SOON_REMINDER, soon);
        day.forEach(one -> activity.reminderSent(one, "DAY"));
        soon.forEach(one -> activity.reminderSent(one, "SOON"));
        return day.size() + soon.size();
    }

    private static boolean isWorthIt(Appointment one, Duration before) {
        return !one.getCreatedAt().plus(JUST_BOOKED).isAfter(one.getStartTime().minus(before));
    }
}
