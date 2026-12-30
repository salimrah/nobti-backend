package ma.nobti.app.activity;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.event.OtpFailedEvent;
import ma.nobti.identity.domain.event.UserAuthenticatedEvent;
import ma.nobti.provider.domain.event.ProviderStatusChangedEvent;
import ma.nobti.provider.domain.model.ProviderStatus;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.AccountDeletionRequested;
import ma.nobti.shared.domain.event.UserSignedUpEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Records what other parts of the backend announce already. Runs in the transaction of the change. */
@Component
@RequiredArgsConstructor
public class ActivityEventListener {

    private final ActivityLog activity;

    @EventListener
    public void on(UserSignedUpEvent event) {
        activity.record(ofUser(ActivityName.ACCOUNT_CREATED, UUID.fromString(event.getUserId())));
    }

    @EventListener
    public void on(AccountDeletionRequested event) {
        activity.record(ofUser(ActivityName.ACCOUNT_DELETED, event.getUserId()));
    }

    @EventListener
    public void on(UserAuthenticatedEvent event) {
        activity.record(ofUser(ActivityName.LOGIN_DONE, UUID.fromString(event.getUserId())).with("way", event.getMethod()));
    }

    /** The change that belongs to a wrong code may be rolled back. */
    @EventListener
    public void on(OtpFailedEvent event) {
        activity.recordAnyway(ofUser(ActivityName.LOGIN_FAILED, null).with("way", "otp"));
    }

    @EventListener
    public void on(ProviderStatusChangedEvent event) {
        ActivityName name = nameOf(event.oldStatus(), event.newStatus());
        if (name != null) {
            activity.record(ActivityEvent.of(name, event.providerId(), null, null));
        }
    }

    static ActivityName nameOf(ProviderStatus from, ProviderStatus to) {
        if (from == to) {
            return null;
        }
        return switch (to) {
            case ACTIVE -> from == ProviderStatus.INACTIVE
                    ? ActivityName.BUSINESS_REACTIVATED : ActivityName.BUSINESS_APPROVED;
            case REJECTED -> ActivityName.BUSINESS_REJECTED;
            case PENDING -> ActivityName.BUSINESS_SENT_AGAIN;
            case INACTIVE -> ActivityName.BUSINESS_SUSPENDED;
            default -> null;
        };
    }

    private static ActivityEvent ofUser(ActivityName name, UUID userId) {
        return ActivityEvent.of(name, null, userId, null);
    }
}
