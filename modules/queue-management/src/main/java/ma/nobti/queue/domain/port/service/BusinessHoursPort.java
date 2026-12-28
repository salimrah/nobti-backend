package ma.nobti.queue.domain.port.service;

import java.time.ZoneId;
import java.util.UUID;

public interface BusinessHoursPort {

    boolean isOpenNow(UUID providerId);

    /** The zone that decides when a day begins for the provider. */
    ZoneId zoneOf(UUID providerId);
}
