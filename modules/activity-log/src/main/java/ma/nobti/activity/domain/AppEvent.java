package ma.nobti.activity.domain;

import ma.nobti.shared.domain.activity.ActivityName;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Something that happened in the app, after it was checked. */
public record AppEvent(UUID id, ActivityName name, Instant occurredAt, UUID sessionId, UUID providerId,
                       Map<String, Object> props) {}
