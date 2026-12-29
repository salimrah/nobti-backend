package ma.nobti.shared.domain.port;

import java.util.List;
import java.util.UUID;

public interface FcmTokenQueryPort {
    /** One for every phone on which the user is signed in. */
    List<String> findFcmTokensByUserId(UUID userId);
    void invalidateToken(String fcmToken);
}
