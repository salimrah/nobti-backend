package ma.nobti.app.activity;

import ma.nobti.identity.domain.event.UserAuthenticatedEvent;
import ma.nobti.provider.domain.model.ProviderStatus;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ActivityEventListenerTest {

    @Test
    void everyChangeOfABusinessHasItsName() {
        assertThat(ActivityEventListener.nameOf(ProviderStatus.PENDING, ProviderStatus.ACTIVE))
                .isEqualTo(ActivityName.BUSINESS_APPROVED);
        assertThat(ActivityEventListener.nameOf(ProviderStatus.INACTIVE, ProviderStatus.ACTIVE))
                .isEqualTo(ActivityName.BUSINESS_REACTIVATED);
        assertThat(ActivityEventListener.nameOf(ProviderStatus.REJECTED, ProviderStatus.PENDING))
                .isEqualTo(ActivityName.BUSINESS_SENT_AGAIN);
        assertThat(ActivityEventListener.nameOf(ProviderStatus.ACTIVE, ProviderStatus.ACTIVE)).isNull();
    }

    @Test
    void aSignInSaysHow() {
        ActivityLog activity = mock(ActivityLog.class);
        UUID user = UUID.randomUUID();

        new ActivityEventListener(activity).on(new UserAuthenticatedEvent(user.toString(), "otp:sms"));

        verify(activity).record(argThat(event -> event.name() == ActivityName.LOGIN_DONE
                && user.equals(event.userId()) && "otp:sms".equals(event.props().get("way"))));
    }
}
