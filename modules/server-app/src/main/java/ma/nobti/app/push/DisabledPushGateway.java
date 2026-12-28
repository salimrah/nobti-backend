package ma.nobti.app.push;

import ma.nobti.shared.domain.exception.PushDisabledException;
import ma.nobti.shared.domain.port.PushGateway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Selected with {@code NOTIFICATION_PROVIDER=none}: push notifications are off. */
@Component
@ConditionalOnProperty(name = "app.notification.provider", havingValue = "none")
public class DisabledPushGateway implements PushGateway {

    @Override
    public void send(String token, String title, String body, Map<String, String> data) {
        throw new PushDisabledException();
    }
}
