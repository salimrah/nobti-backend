package ma.nobti.identity.application.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public record OtpVerifyRequest(
        @NotBlank String challengeId,
        @NotBlank String code,
        UUID deviceId
) {}