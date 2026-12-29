package ma.nobti.booking.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.application.dto.AppointmentOutcomesRequest.Answer;
import ma.nobti.booking.application.dto.AppointmentResponse;
import ma.nobti.booking.domain.model.Appointment;
import ma.nobti.booking.domain.model.AppointmentStatus;
import ma.nobti.booking.domain.port.AppointmentRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Owners forget to say what became of an appointment, so we ask them afterwards. */
@Service
@RequiredArgsConstructor
public class AppointmentOutcomeService {

    /** Later than this, nobody remembers. */
    static final Duration ASK_FOR = Duration.ofDays(3);

    private final AppointmentRepository appointments;
    private final BookingApplicationService bookings;
    private final AppointmentActivity activity;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<AppointmentResponse> unanswered(UUID providerId) {
        Instant now = clock.instant();
        return bookings.forBusiness(appointments.findUnanswered(providerId, now.minus(ASK_FOR), now));
    }

    @Transactional
    public void answer(UUID providerId, List<Answer> answers) {
        for (Answer answer : answers) {
            Appointment one = appointments.findById(answer.appointmentId())
                    .filter(found -> found.getProviderId().equals(providerId))
                    .orElseThrow(() -> new AccessDeniedException("Not an appointment of this provider"));
            if (one.getStatus() != AppointmentStatus.CONFIRMED || one.getEndTime().isAfter(clock.instant())) {
                continue;
            }
            if (answer.came()) {
                one.complete();
                activity.completed(one, true);
            } else {
                one.markNoShow();
                activity.noShow(one, true);
            }
            appointments.save(one);
        }
    }

    /** Only in the recorded data: "unknown" must never be taken for "came". The appointment stays as it is. */
    @Transactional
    public int recordUnknown() {
        Instant now = clock.instant();
        List<Appointment> unknown = appointments.findNewlyUnknown(now.minus(ASK_FOR)).stream()
                .filter(one -> appointments.claimOutcomeUnknown(one.getId(), now) == 1).toList();
        unknown.forEach(activity::outcomeUnknown);
        return unknown.size();
    }
}
