package ma.nobti.queue.infra;

import ma.nobti.queue.application.service.QueueApplicationService;
import ma.nobti.queue.application.service.WaitEstimateCalculator;
import ma.nobti.queue.domain.model.QueueMember;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.port.QueueMemberRepository;
import ma.nobti.queue.domain.port.QueueNotificationPort;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Component
public class ReminderSafetyNet {

    private static final Logger log = LoggerFactory.getLogger(ReminderSafetyNet.class);

    private final QueueMemberRepository memberRepository;
    private final QueueApplicationService queueApplicationService;
    private final QueueNotificationPort notificationPort;

    @Value("${queue.notification.reminder-before-minutes:5}")
    private int reminderBeforeMinutes;

    public ReminderSafetyNet(QueueMemberRepository memberRepository, QueueApplicationService queueApplicationService,
                             QueueNotificationPort notificationPort) {
        this.memberRepository = memberRepository;
        this.queueApplicationService = queueApplicationService;
        this.notificationPort = notificationPort;
    }

    @Scheduled(fixedRateString = "${queue.notification.poll-interval-ms:60000}")
    @SchedulerLock(name = "reminder-safety-net", lockAtMostFor = "2m", lockAtLeastFor = "10s")
    public void checkPendingReminders() {
        Instant now = Instant.now();
        Instant threshold = now.plus(reminderBeforeMinutes, ChronoUnit.MINUTES);

        List<QueueMember> due = memberRepository.findDueForReminder(
                QueueMemberStatus.WAITING,
                threshold
        );

        if (due.isEmpty()) {
            return;
        }

        log.info("Safety net: found {} members approaching their turn", due.size());

        for (QueueMember member : due) {
            try {
                if (!queueApplicationService.markNotified(member.getQueue().getProviderId(), member.getId())) {
                    continue;
                }
                notificationPort.notifyEstimatedWait(member.getClientId(), member.getQueue().getProviderId(),
                        WaitEstimateCalculator.minutesUntil(member.getEstimatedStartTime()),
                        TurnReminderJob.reference(member.getQueue().getProviderId()));
                log.info("Safety net: sent reminder to client {} (position {}, estimated start {})",
                        member.getClientId(), member.getPosition(), member.getEstimatedStartTime());
            } catch (Exception e) {
                log.error("Safety net: failed to notify client {}", member.getClientId(), e);
            }
        }
    }
}
