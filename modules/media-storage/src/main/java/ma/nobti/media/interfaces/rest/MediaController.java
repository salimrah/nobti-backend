package ma.nobti.media.interfaces.rest;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.nobti.media.application.dto.AddMediaRequest;
import ma.nobti.media.application.dto.AddProviderMediaRequest;
import ma.nobti.media.application.dto.ProviderMediaResponse;
import ma.nobti.media.application.dto.ReviewMediaResponse;
import ma.nobti.media.application.service.MediaApplicationService;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MediaController {

    private final MediaApplicationService mediaService;
    private final ProviderLookupPort providerLookupPort;

    @GetMapping("/reviews/{reviewId}/media")
    public ResponseEntity<List<ReviewMediaResponse>> getReviewMedia(@PathVariable UUID reviewId) {
        return ResponseEntity.ok(mediaService.getReviewMedia(reviewId));
    }

    @PostMapping("/reviews/{reviewId}/media")
    public ResponseEntity<ReviewMediaResponse> addMedia(
        @AuthenticationPrincipal(expression = "id") UUID userId,
        @PathVariable UUID reviewId,
        @Valid @RequestBody AddMediaRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mediaService.addMedia(userId, reviewId, request));
    }

    @DeleteMapping("/media/{mediaId}")
    public ResponseEntity<Void> removeMedia(@AuthenticationPrincipal(expression = "id") UUID userId, @PathVariable UUID mediaId) {
        mediaService.removeMedia(userId, mediaId);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/providers/{id}/media")
    public ResponseEntity<List<ProviderMediaResponse>> getProviderMedia(@PathVariable UUID id) {
        return ResponseEntity.ok(mediaService.getProviderMedia(id));
    }

    @PostMapping("/providers/self/media")
    public ResponseEntity<ProviderMediaResponse> addProviderMedia(
        @AuthenticationPrincipal(expression = "id") UUID userId,
        @Valid @RequestBody AddProviderMediaRequest request
    ) {
        UUID providerId = getProviderId(userId);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(mediaService.addProviderMedia(providerId, request));
    }

    @DeleteMapping("/providers/self/media/{mediaId}")
    public ResponseEntity<Void> removeProviderMedia(@AuthenticationPrincipal(expression = "id") UUID userId, @PathVariable UUID mediaId) {
        mediaService.removeProviderMedia(getProviderId(userId), mediaId);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/providers/self/media/{mediaId}/order")
    public ResponseEntity<ProviderMediaResponse> updateProviderMediaOrder(
        @AuthenticationPrincipal(expression = "id") UUID userId,
        @PathVariable UUID mediaId,
        @RequestBody Map<String, Integer> body
    ) {
        return ResponseEntity.ok(mediaService.updateProviderMediaOrder(getProviderId(userId), mediaId, body.get("mediaOrder")));
    }

    private UUID getProviderId(UUID userId) {
        return providerLookupPort.findProviderIdByUserId(userId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No provider profile found"));
    }
}
