package ma.nobti.identity.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.port.UserDataPurgePort;
import ma.nobti.identity.domain.repository.UserRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Erases the personal data of accounts that were deleted 30 days ago. */
@Component
@RequiredArgsConstructor
public class UserPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(UserPurgeJob.class);
    private static final Duration PURGE_AFTER = Duration.ofDays(30);

    private final UserRepository users;
    private final UserDataPurgePort userData;
    private final TransactionTemplate transaction;

    @Scheduled(cron = "0 0 5 * * *")
    @SchedulerLock(name = "user-purge", lockAtMostFor = "1h", lockAtLeastFor = "5m")
    public void purgeDeletedUsers() {
        for (UUID userId : users.findIdsToPurge(Instant.now().minus(PURGE_AFTER))) {
            try {
                // One transaction per user: a failure must not undo or stop the others.
                transaction.executeWithoutResult(status -> {
                    userData.purge(userId);
                    users.anonymize(userId, Instant.now());
                });
                log.info("Purged deleted user {}", userId);
            } catch (RuntimeException e) {
                log.error("Failed to purge user {}, will retry tomorrow", userId, e);
            }
        }
    }
}
