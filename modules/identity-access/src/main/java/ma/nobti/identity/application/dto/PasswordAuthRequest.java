package ma.nobti.identity.application.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record PasswordAuthRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank String password,
        UUID deviceId
) {}
