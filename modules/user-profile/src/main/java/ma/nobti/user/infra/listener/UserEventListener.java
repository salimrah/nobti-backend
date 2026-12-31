package ma.nobti.user.infra.listener;

import org.springframework.transaction.event.TransactionPhase;
import ma.nobti.shared.domain.event.UserSignedUpEvent;
import ma.nobti.shared.domain.event.UserStatusChangedEvent;
import ma.nobti.user.domain.model.UserView;
import ma.nobti.user.domain.port.UserViewRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

/** Writes in the transaction of the event, so both are saved or neither. */
@Component
public class UserEventListener {

    private static final Logger log = LoggerFactory.getLogger(UserEventListener.class);

    private final UserViewRepository userViewRepository;

    public UserEventListener(UserViewRepository userViewRepository) {
        this.userViewRepository = userViewRepository;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onUserSignedUp(UserSignedUpEvent event) {
        log.info("onUserSignedUp event received: userId={}, status={}", event.getUserId(), event.getStatus());
        UserView view = new UserView(
                UUID.fromString(event.getUserId()),
                event.getEmail(),
                event.getPhone(),
                event.getStatus(),
                event.getOnboardingStatus(),
                java.time.Instant.now()
        );
        var saved = userViewRepository.save(view);
        log.info("UserView saved successfully for userId={}, id={}", event.getUserId(), saved.getId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onUserStatusChanged(UserStatusChangedEvent event) {
        userViewRepository.findById(event.getUserId()).ifPresent(view -> {
            view.copyStatus(event.getNewStatus());
            userViewRepository.save(view);
        });
    }
}
