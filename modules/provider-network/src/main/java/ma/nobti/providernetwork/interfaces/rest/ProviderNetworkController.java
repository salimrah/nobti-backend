package ma.nobti.providernetwork.interfaces.rest;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.nobti.providernetwork.application.dto.AddNetworkPartnerRequest;
import ma.nobti.providernetwork.application.dto.NetworkPartnerResponse;
import ma.nobti.providernetwork.application.service.ProviderNetworkApplicationService;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ProviderNetworkController {

    private final ProviderNetworkApplicationService networkService;
    private final ProviderLookupPort providerLookupPort;

    @PostMapping("/api/v1/providers/self/network")
    public ResponseEntity<NetworkPartnerResponse> addPartner(
        @AuthenticationPrincipal(expression = "id") UUID userId,
        @Valid @RequestBody AddNetworkPartnerRequest request
    ) {
        UUID providerId = getProviderId(userId);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(networkService.addPartner(providerId, request));
    }

    @GetMapping("/api/v1/providers/{id}/network")
    public ResponseEntity<List<NetworkPartnerResponse>> getNetworkPartners(@PathVariable UUID id) {
        return ResponseEntity.ok(networkService.getNetworkPartners(id));
    }

    @GetMapping("/api/v1/providers/self/network")
    public ResponseEntity<List<NetworkPartnerResponse>> getMyNetwork(@AuthenticationPrincipal(expression = "id") UUID userId) {
        UUID providerId = getProviderId(userId);
        return ResponseEntity.ok(networkService.getNetworkPartners(providerId));
    }

    @DeleteMapping("/api/v1/providers/self/network/{partnerId}")
    public ResponseEntity<Void> removePartner(@AuthenticationPrincipal(expression = "id") UUID userId, @PathVariable UUID partnerId) {
        networkService.removePartner(getProviderId(userId), partnerId);
        return ResponseEntity.ok().build();
    }

    private UUID getProviderId(UUID userId) {
        return providerLookupPort.findProviderIdByUserId(userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No provider profile found"));
    }
}
