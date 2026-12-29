package ma.nobti.user.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.booking.domain.port.service.BookingClientNamesPort;
import ma.nobti.queue.domain.port.service.ClientDisplayNamePort;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** The business sees the same name for an appointment as in its queue. */
@Component
@RequiredArgsConstructor
public class BookingClientNamesAdapter implements BookingClientNamesPort {

    private final ClientDisplayNamePort displayNames;

    @Override
    public Map<UUID, String> clientNames(Collection<UUID> userIds) {
        return displayNames.findDisplayNames(userIds);
    }
}
