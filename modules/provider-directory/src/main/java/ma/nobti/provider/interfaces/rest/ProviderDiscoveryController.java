package ma.nobti.provider.interfaces.rest;

import lombok.RequiredArgsConstructor;
import ma.nobti.provider.application.dto.DayHours;
import ma.nobti.provider.application.dto.NearbyProviderResponse;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.application.dto.ProviderServiceResponse;
import ma.nobti.provider.application.service.BusinessHoursService;
import ma.nobti.provider.application.service.ProviderCatalogService;
import ma.nobti.provider.application.service.ProviderFeedbackService;
import ma.nobti.provider.application.service.ProviderListingService;
import ma.nobti.provider.application.service.ProviderProfileService;
import ma.nobti.provider.application.service.ProviderDiscoveryService;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.user.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/providers")
@Tag(name = "Provider Discovery", description = "Public provider search and discovery")
@RequiredArgsConstructor
public class ProviderDiscoveryController {

    private final ProviderCatalogService providerCatalogService;
    private final ProviderFeedbackService providerFeedbackService;
    private final ProviderListingService providerListingService;
    private final ProviderProfileService providerProfileService;
    private final ProviderDiscoveryService discoveryService;
    private final BusinessHoursService businessHoursService;

    @Operation(summary = "Get all active providers (paginated)")
    @GetMapping
    public ResponseEntity<PagedResponse<ProviderResponse>> getAllProviders(Pageable pageable) {
        return ResponseEntity.ok(providerListingService.getAllActive(pageable));
    }

    @Operation(summary = "Get provider by ID")
    @GetMapping("/{id}")
    public ResponseEntity<ProviderResponse> getProvider(@PathVariable UUID id) {
        return ResponseEntity.ok(providerProfileService.getProvider(id));
    }

    @Operation(summary = "Get a provider's active services")
    @GetMapping("/{id}/services")
    public ResponseEntity<java.util.List<ProviderServiceResponse>> getProviderServices(@PathVariable UUID id) {
        return ResponseEntity.ok(providerCatalogService.getServices(id));
    }

    @Operation(summary = "Get a provider's opening hours, all seven days from Monday")
    @GetMapping("/{id}/hours")
    public ResponseEntity<List<DayHours>> getProviderHours(@PathVariable UUID id) {
        return ResponseEntity.ok(businessHoursService.getPublicHours(id));
    }

    @Operation(summary = "Get customer's favorite providers")
    @GetMapping("/favorites")
    public ResponseEntity<List<ProviderResponse>> getFavorites(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(providerFeedbackService.getCustomerFavorites(user.id()));
    }

    @Operation(summary = "Search providers by free text and/or category (paginated)")
    @GetMapping("/search")
    public ResponseEntity<PagedResponse<ProviderResponse>> search(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            Pageable pageable) {
        // Free-text search takes precedence; otherwise fall back to category; otherwise all active.
        if (q != null && !q.isBlank()) {
            return ResponseEntity.ok(providerListingService.searchByText(q.trim(), pageable));
        }
        if (category != null && !category.isBlank()) {
            return ResponseEntity.ok(providerListingService.searchByCategory(category, pageable));
        }
        return ResponseEntity.ok(providerListingService.getAllActive(pageable));
    }

    @GetMapping("/nearby")
    public ResponseEntity<PagedResponse<NearbyProviderResponse>> getNearbyProviders(
            @RequestParam BigDecimal lat,
            @RequestParam BigDecimal lon,
            @RequestParam(defaultValue = "10") double radiusKm,
            Pageable pageable) {
        return ResponseEntity.ok(discoveryService.findNearby(lat, lon, radiusKm, pageable));
    }
}
