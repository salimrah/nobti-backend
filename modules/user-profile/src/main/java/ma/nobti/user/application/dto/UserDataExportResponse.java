package ma.nobti.user.application.dto;

import ma.nobti.shared.domain.model.UserStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record UserDataExportResponse(
        UUID userId,
        String email,
        String phone,
        UserStatus status,
        String firstName,
        String lastName,
        String profilePictureUrl,
        Set<String> roles,
        Instant createdAt,
        /** Everything else that is stored about the user, by kind. */
        Map<String, List<Map<String, Object>>> records
) {}
