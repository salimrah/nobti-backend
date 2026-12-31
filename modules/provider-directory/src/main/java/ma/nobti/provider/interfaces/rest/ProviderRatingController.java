package ma.nobti.provider.interfaces.rest;

import ma.nobti.provider.application.service.ProviderFeedbackService;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/providers/{providerId}")
public class ProviderRatingController {

    private final ProviderFeedbackService providerFeedbackService;

    public ProviderRatingController(ProviderFeedbackService providerFeedbackService) {
        this.providerFeedbackService = providerFeedbackService;
    }

    @PostMapping("/ratings")
    public ResponseEntity<Void> rateProvider(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID providerId,
            @RequestParam int value,
            @RequestParam(required = false) String comment) {
        providerFeedbackService.rateProvider(user.id(), providerId, value, comment);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/ratings/average")
    public ResponseEntity<Double> getAverageRating(@PathVariable UUID providerId) {
        return ResponseEntity.ok(providerFeedbackService.getAverageRating(providerId));
    }

    @PostMapping("/favorite")
    public ResponseEntity<Void> toggleFavorite(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID providerId,
            @RequestParam boolean favorite) {
        providerFeedbackService.toggleFavorite(user.id(), providerId, favorite);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/favorite")
    public ResponseEntity<Boolean> isFavorite(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID providerId) {
        return ResponseEntity.ok(providerFeedbackService.isFavorite(user.id(), providerId));
    }
}
