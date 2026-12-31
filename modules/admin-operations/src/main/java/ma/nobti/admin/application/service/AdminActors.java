package ma.nobti.admin.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.shared.domain.port.AdminUserDirectoryPort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** Names the administrator who does something, for the audit trail. */
@Component
@RequiredArgsConstructor
public class AdminActors {

    private final AdminUserDirectoryPort adminUserDirectoryPort;

    /** Falls back to the actor's profile name when the token carries no email. */
    public String nameOf(UUID actorId, String label) {
        if (label != null && !label.isBlank()) {
            return label;
        }
        return adminUserDirectoryPort.displayNames(List.of(actorId))
                .getOrDefault(actorId, actorId.toString());
    }
}
