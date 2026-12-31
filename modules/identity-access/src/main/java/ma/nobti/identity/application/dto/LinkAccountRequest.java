package ma.nobti.identity.application.dto;

import jakarta.validation.constraints.NotNull;
import ma.nobti.identity.domain.model.SocialProvider;

public record LinkAccountRequest(
        @NotNull SocialProvider provider,
        String idToken,
        String accessToken,
        String email
) {}
