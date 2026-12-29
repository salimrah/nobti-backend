package ma.nobti.queue.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.queue.application.service.QueueWaitlistApplicationService;
import ma.nobti.queue.domain.port.service.QueueWaitlistRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Nobody presses a button when the opening hours begin, so this tells the people who wait for that. */
@Component
@RequiredArgsConstructor
public class WaitlistOpeningJob {

    private static final Logger log = LoggerFactory.getLogger(WaitlistOpeningJob.class);

    private final QueueWaitlistRepository waitlist;
    private final QueueWaitlistApplicationService service;

    @Scheduled(fixedDelayString = "${queue.waitlist.poll-interval-ms:60000}")
    @SchedulerLock(name = "waitlist-opening", lockAtMostFor = "5m", lockAtLeastFor = "10s")
    public void tellWhenOpen() {
        for (UUID providerId : waitlist.findProvidersWithWaiting()) {
            try {
                int told = service.notifyIfOpen(providerId);
                if (told > 0) {
                    log.info("Told {} people that provider {} is open", told, providerId);
                }
            } catch (RuntimeException e) {
                log.error("Could not tell the waitlist of provider {}", providerId, e);
            }
        }
    }
}
