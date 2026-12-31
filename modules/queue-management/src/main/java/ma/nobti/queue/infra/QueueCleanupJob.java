package ma.nobti.queue.infra;

import ma.nobti.queue.application.service.QueueApplicationService;
import ma.nobti.queue.domain.model.QueueMemberStatus;
import ma.nobti.queue.domain.port.QueueMemberRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Component
public class QueueCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(QueueCleanupJob.class);
    /** Statistics look back 30 days; the visits themselves are kept in the client's service history. */
    private static final int KEEP_FINISHED_DAYS = 90;

    private final QueueApplicationService queueApplicationService;
    private final QueueMemberRepository memberRepository;

    public QueueCleanupJob(QueueApplicationService queueApplicationService, QueueMemberRepository memberRepository) {
        this.queueApplicationService = queueApplicationService;
        this.memberRepository = memberRepository;
    }

    @Scheduled(cron = "0 0 2 * * *")
    @SchedulerLock(name = "queue-cleanup-finished", lockAtMostFor = "10m", lockAtLeastFor = "1m")
    public void deleteFinishedMembers() {
        int deleted = memberRepository.deleteFinishedBefore(
                List.of(QueueMemberStatus.COMPLETED, QueueMemberStatus.CANCELLED),
                Instant.now().minus(KEEP_FINISHED_DAYS, ChronoUnit.DAYS));
        log.info("Deleted {} finished queue members", deleted);
    }

    @Scheduled(cron = "0 0 3 * * *")
    @SchedulerLock(name = "queue-cleanup-abandoned", lockAtMostFor = "10m", lockAtLeastFor = "1m")
    public void cancelAbandonedMembers() {
        Instant cutoff = Instant.now().minus(2, ChronoUnit.HOURS);
        for (UUID providerId : memberRepository.findProvidersWithMembersBefore(QueueMemberStatus.UNFINISHED, cutoff)) {
            try {
                int cancelled = queueApplicationService.cancelMembersOlderThan(providerId, cutoff);
                log.info("Cancelled {} abandoned members at provider {}", cancelled, providerId);
            } catch (RuntimeException e) {
                log.error("Could not cancel abandoned members at provider {}", providerId, e);
            }
        }
    }
}
