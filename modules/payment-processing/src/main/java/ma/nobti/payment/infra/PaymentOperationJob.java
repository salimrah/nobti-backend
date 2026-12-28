package ma.nobti.payment.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.payment.application.service.PaymentOperationExecutor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Repeats payment operations that have no confirmed outcome yet. */
@Component
@RequiredArgsConstructor
public class PaymentOperationJob {

    private final PaymentOperationExecutor executor;

    @Scheduled(initialDelay = 60_000, fixedDelay = 300_000)
    @SchedulerLock(name = "payment-operation-retry", lockAtMostFor = "30m", lockAtLeastFor = "30s")
    public void retryPending() {
        executor.retryPending();
    }
}
