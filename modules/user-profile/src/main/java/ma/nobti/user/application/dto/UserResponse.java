package ma.nobti.user.application.dto;

import ma.nobti.shared.domain.model.UserStatus;

import java.util.Set;

public record UserResponse(
        String id,
        String phone,
        String email,
        UserStatus status,
        String firstName,
        String lastName,
        String profilePictureUrl,
        Set<String> roles
) {}
