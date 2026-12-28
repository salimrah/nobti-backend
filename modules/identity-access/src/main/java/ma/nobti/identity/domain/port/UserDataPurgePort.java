package ma.nobti.identity.domain.port;

import java.util.UUID;

/**
 * Erases a deleted user's personal data in every module. Implemented in the composition root so
 * identity does not depend on the other modules.
 */
public interface UserDataPurgePort {
    void purge(UUID userId);
}
