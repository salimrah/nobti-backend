package ma.nobti.booking.domain.port;

import java.util.Optional;
import java.time.ZoneId;
import java.time.Duration;
import java.util.UUID;

/** Booking policy configured per provider (with safe defaults when unset). */
public interface ProviderBookingPolicyPort {

    BookingPolicy policy(UUID providerId);

    /** How long one of the provider's own services takes; empty if it is not offered (any more). */
    Optional<Duration> serviceDuration(UUID providerId, UUID serviceId);

    /**
     * @param appointmentsEnabled false as well while the provider is not active
     * @param zone                the zone of the provider's bookable times
     */
    record BookingPolicy(boolean appointmentsEnabled, int cancellationWindowMinutes, ZoneId zone) {

        public Duration cancellationWindow() {
            return Duration.ofMinutes(cancellationWindowMinutes);
        }
    }
}
