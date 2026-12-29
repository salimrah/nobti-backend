package ma.nobti.booking.domain.port.service;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** The names of what was booked, by id. An id that no longer exists is left out. */
public interface AppointmentNamesPort {

    Map<UUID, String> providerNames(Collection<UUID> providerIds);

    /** Also of services that are not offered any more. */
    Map<UUID, String> serviceNames(Collection<UUID> serviceIds);
}
