package ma.nobti.booking.domain.port.service;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** The names of the clients who booked, by user id, for the business only. Clients without a name are left out. */
public interface BookingClientNamesPort {

    Map<UUID, String> clientNames(Collection<UUID> userIds);
}
