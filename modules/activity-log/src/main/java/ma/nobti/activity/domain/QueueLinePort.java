package ma.nobti.activity.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Who is in line now, according to the queues themselves. */
public interface QueueLinePort {

    record InLine(UUID visitId, UUID providerId, Instant joinedAt) {}

    List<InLine> inLine();
}
