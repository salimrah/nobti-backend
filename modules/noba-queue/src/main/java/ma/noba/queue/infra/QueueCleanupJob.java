package ma.noba.queue.infra;

import ma.noba.queue.application.service.QueueApplicationService;
import ma.noba.queue.domain.model.QueueMemberStatus;
import ma.noba.queue.domain.port.service.QueueMemberRepository;
import ma.noba.shared.infra.lock.RedisDistributedLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "redis.enabled", havingValue = "true")
public class QueueCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(QueueCleanupJob.class);
    private static final Duration LOCK_TTL = Duration.ofMinutes(10);
    /** Statistics look back 30 days; the visits themselves are kept in the client's service history. */
    private static final int KEEP_FINISHED_DAYS = 90;

    private final QueueApplicationService queueService;
    private final QueueMemberRepository memberRepository;
    private final RedisDistributedLock distributedLock;

    public QueueCleanupJob(QueueApplicationService queueService, QueueMemberRepository memberRepository,
                           RedisDistributedLock distributedLock) {
        this.queueService = queueService;
        this.memberRepository = memberRepository;
        this.distributedLock = distributedLock;
    }

    @Scheduled(cron = "0 0 2 * * *")
    public void deleteFinishedMembers() {
        if (!distributedLock.tryLock("queue-cleanup-finished", LOCK_TTL)) {
            return;
        }
        try {
            int deleted = memberRepository.deleteFinishedBefore(
                    List.of(QueueMemberStatus.COMPLETED, QueueMemberStatus.CANCELLED),
                    Instant.now().minus(KEEP_FINISHED_DAYS, ChronoUnit.DAYS));
            log.info("Deleted {} finished queue members", deleted);
        } finally {
            distributedLock.release("queue-cleanup-finished");
        }
    }

    @Scheduled(cron = "0 0 3 * * *")
    public void cancelAbandonedMembers() {
        if (!distributedLock.tryLock("queue-cleanup-abandoned", LOCK_TTL)) {
            return;
        }
        try {
            Instant cutoff = Instant.now().minus(2, ChronoUnit.HOURS);
            for (UUID providerId : memberRepository.findProvidersWithMembersBefore(QueueMemberStatus.UNFINISHED, cutoff)) {
                try {
                    int cancelled = queueService.cancelMembersOlderThan(providerId, cutoff);
                    log.info("Cancelled {} abandoned members at provider {}", cancelled, providerId);
                } catch (RuntimeException e) {
                    log.error("Could not cancel abandoned members at provider {}", providerId, e);
                }
            }
        } finally {
            distributedLock.release("queue-cleanup-abandoned");
        }
    }
}
