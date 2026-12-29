package ma.nobti.provider.interfaces.rest.profile;

import ma.nobti.provider.application.dto.AccessibilityRequest;
import ma.nobti.provider.application.dto.AddServiceRequest;
import ma.nobti.provider.application.dto.BusinessHoursRequest;
import ma.nobti.provider.application.dto.CreateProviderRequest;
import ma.nobti.provider.application.dto.DayHours;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.application.dto.ProviderServiceResponse;
import ma.nobti.provider.application.dto.ProviderSettingsRequest;
import ma.nobti.provider.application.dto.ProviderSettingsResponse;
import ma.nobti.provider.application.dto.ServiceCategoryResponse;
import ma.nobti.provider.application.service.BusinessHoursService;
import ma.nobti.provider.application.service.ProviderApplicationService;
import ma.nobti.provider.application.service.ProviderSettingsService;
import ma.nobti.shared.domain.user.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/providers/self")
public class ProviderProfileController {

    private final ProviderApplicationService providerService;
    private final BusinessHoursService businessHoursService;
    private final ProviderSettingsService providerSettingsService;

    public ProviderProfileController(ProviderApplicationService providerService, BusinessHoursService businessHoursService, ProviderSettingsService providerSettingsService) {
        this.providerService = providerService;
        this.businessHoursService = businessHoursService;
        this.providerSettingsService = providerSettingsService;
    }

    @PostMapping
    public ResponseEntity<ProviderResponse> createProvider(
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody CreateProviderRequest request) {
        ProviderResponse response = providerService.createProvider(user.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/providers/" + response.id())).body(response);
    }

    @GetMapping
    public ResponseEntity<ProviderResponse> getMyProvider(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(providerService.getMyProvider(user.id()));
    }

    @PutMapping
    public ResponseEntity<ProviderResponse> updateProvider(
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody CreateProviderRequest request) {
        return ResponseEntity.ok(providerService.updateProvider(user.id(), request));
    }

    @PostMapping("/apply-again")
    public ResponseEntity<ProviderResponse> applyAgain(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(providerService.applyAgain(user.id()));
    }

    @PostMapping("/services")
    public ResponseEntity<ProviderServiceResponse> addService(
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody AddServiceRequest request) {
        ProviderServiceResponse response = providerService.addService(user.id(), request);
        return ResponseEntity.created(URI.create("/api/v1/providers/self/services/" + response.id())).body(response);
    }

    @GetMapping("/services")
    public ResponseEntity<List<ProviderServiceResponse>> getMyServices(@AuthenticationPrincipal UserPrincipal user) {
        ProviderResponse provider = providerService.getMyProvider(user.id());
        return ResponseEntity.ok(providerService.getServices(provider.id()));
    }

    @PutMapping("/services/{serviceId}")
    public ResponseEntity<ProviderServiceResponse> updateService(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID serviceId,
            @Valid @RequestBody AddServiceRequest request) {
        return ResponseEntity.ok(providerService.updateService(user.id(), serviceId, request));
    }

    @DeleteMapping("/services/{serviceId}")
    public ResponseEntity<Void> removeService(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID serviceId) {
        providerService.removeService(user.id(), serviceId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/hours")
    public ResponseEntity<List<DayHours>> setBusinessHours(
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody BusinessHoursRequest request) {
        ProviderResponse provider = providerService.getMyProvider(user.id());
        List<DayHours> hours = businessHoursService.setBusinessHours(provider.id(), request);
        return ResponseEntity.ok(hours);
    }

    @GetMapping("/hours")
    public ResponseEntity<List<DayHours>> getBusinessHours(@AuthenticationPrincipal UserPrincipal user) {
        ProviderResponse provider = providerService.getMyProvider(user.id());
        return ResponseEntity.ok(businessHoursService.getBusinessHours(provider.id()));
    }

    @GetMapping("/categories")
    public ResponseEntity<List<ServiceCategoryResponse>> getCategories() {
        return ResponseEntity.ok(providerService.getAllCategories());
    }

    @PutMapping("/priority-queue")
    public ResponseEntity<ProviderResponse> togglePriorityQueue(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam boolean enabled) {
        providerService.togglePriorityQueue(user.id(), enabled);
        return ResponseEntity.ok(providerService.getMyProvider(user.id()));
    }

    @PutMapping("/accessibility")
    public ResponseEntity<ProviderResponse> updateAccessibility(
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody AccessibilityRequest request) {
        return ResponseEntity.ok(providerService.updateAccessibility(user.id(), request));
    }

    @GetMapping("/settings")
    public ResponseEntity<ProviderSettingsResponse> getSettings(@AuthenticationPrincipal UserPrincipal user) {
        ProviderResponse provider = providerService.getMyProvider(user.id());
        return ResponseEntity.ok(providerSettingsService.get(provider.id()));
    }

    @PutMapping("/settings")
    public ResponseEntity<ProviderSettingsResponse> updateSettings(
            @AuthenticationPrincipal UserPrincipal user,
            @Valid @RequestBody ProviderSettingsRequest request) {
        ProviderResponse provider = providerService.getMyProvider(user.id());
        return ResponseEntity.ok(providerSettingsService.update(provider.id(), request));
    }
}
