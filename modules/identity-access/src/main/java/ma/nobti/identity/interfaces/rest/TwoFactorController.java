package ma.nobti.identity.interfaces.rest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import ma.nobti.identity.application.dto.AuthToken;
import ma.nobti.identity.application.service.TotpService;
import ma.nobti.identity.application.service.TwoFactorService;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** TOTP enrolment and the second login step. */
@RestController
@RequestMapping("/api/v1/auth/2fa")
@RequiredArgsConstructor
public class TwoFactorController {

    private final TwoFactorService twoFactor;

    public record CodeRequest(@NotBlank String code) {
    }

    public record VerifyRequest(@NotBlank String mfaToken, @NotBlank String code) {
    }

    public record SetupResponse(String secret, String otpauthUri) {
    }

    @GetMapping
    public ResponseEntity<Map<String, Boolean>> status(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(Map.of("enabled", twoFactor.isEnabled(user.id())));
    }

    @PostMapping("/setup")
    public ResponseEntity<SetupResponse> setup(@AuthenticationPrincipal UserPrincipal user) {
        String label = user.email() != null ? user.email() : user.phone();
        TotpService.Setup setup = twoFactor.startSetup(user.id(), label);
        return ResponseEntity.ok(new SetupResponse(setup.secret(), setup.otpauthUri()));
    }

    @PostMapping("/enable")
    public ResponseEntity<Map<String, Boolean>> enable(@AuthenticationPrincipal UserPrincipal user,
                                                       @Valid @RequestBody CodeRequest request) {
        twoFactor.enable(user.id(), request.code());
        return ResponseEntity.ok(Map.of("enabled", true));
    }

    @PostMapping("/disable")
    public ResponseEntity<Map<String, Boolean>> disable(@AuthenticationPrincipal UserPrincipal user,
                                                        @Valid @RequestBody CodeRequest request) {
        twoFactor.disable(user.id(), request.code());
        return ResponseEntity.ok(Map.of("enabled", false));
    }

    /** Second step of login: exchanges a short-lived MFA token + TOTP code for real tokens. */
    @PostMapping("/verify")
    public AuthToken verify(@Valid @RequestBody VerifyRequest request) {
        return twoFactor.verify(request.mfaToken(), request.code());
    }
}
