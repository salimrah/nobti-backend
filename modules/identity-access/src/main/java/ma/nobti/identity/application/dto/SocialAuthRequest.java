package ma.nobti.identity.application.dto;

import jakarta.validation.constraints.NotNull;
import ma.nobti.identity.domain.model.SocialProvider;

import java.util.UUID;

public record SocialAuthRequest(
        @NotNull SocialProvider provider,
        String idToken,
        String accessToken,
        UUID deviceId
) {}

