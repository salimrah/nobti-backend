package ma.nobti.media.domain.port;

import java.util.Optional;
import java.util.UUID;

/** Tells who wrote a review; reviews belong to the provider module. */
public interface ReviewAuthorPort {
    Optional<UUID> findAuthorId(UUID reviewId);
}
