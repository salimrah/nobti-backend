package ma.nobti.activity.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppActivityPort {

    /** Empty when the person was never asked. */
    Optional<Boolean> permission(UUID userId);

    void savePermission(UUID userId, boolean granted, String version);

    /** Events that are stored already are left out. */
    void save(UUID userId, List<AppEvent> events);

    /** Counts what was not stored. More than zero means that the app and the backend do not fit together. */
    void countRefused(String name, int count);
}
