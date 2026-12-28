package ma.nobti.identity.infrastructure.listener;

import org.springframework.transaction.event.TransactionPhase;
import ma.nobti.identity.domain.model.User;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.shared.domain.event.UserOnboardingCompletedEvent;
import ma.nobti.shared.domain.model.OnboardingStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Writes in the transaction of the event, so both are saved or neither. */
@Component
public class IdentityOnboardingListener {

    private static final Logger log = LoggerFactory.getLogger(IdentityOnboardingListener.class);

    private final UserRepository userRepository;

    public IdentityOnboardingListener(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onUserOnboardingCompleted(UserOnboardingCompletedEvent event) {
        userRepository.findById(event.getUserId()).ifPresentOrElse(user -> {
            user.setOnboardingStatus(OnboardingStatus.COMPLETED);
            userRepository.save(user);
            log.info("Onboarding completed for userId={}", event.getUserId());
        }, () -> log.warn("User not found for onboarding completion: userId={}", event.getUserId()));
    }
}
