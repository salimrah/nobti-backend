package ma.nobti.notification.interfaces.rest;

import lombok.RequiredArgsConstructor;
import ma.nobti.notification.application.dto.CampaignStatsView;
import ma.nobti.notification.application.dto.CampaignView;
import ma.nobti.notification.application.dto.SendCampaignRequest;
import ma.nobti.notification.application.service.AdminCampaignService;
import ma.nobti.shared.application.dto.PagedResponse;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

/** Platform broadcasts from the operations console. */
@RestController
@RequestMapping("/api/v1/admin/notifications")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminBroadcastController {

    private final AdminCampaignService campaigns;

    @GetMapping("/broadcast/preview")
    public ResponseEntity<Map<String, Long>> preview(@RequestParam(defaultValue = "ALL") String audience) {
        return ResponseEntity.ok(Map.of("recipients", campaigns.preview(audience)));
    }

    @PostMapping("/broadcast")
    public ResponseEntity<CampaignView> send(@AuthenticationPrincipal UserPrincipal principal,
                                             @RequestBody SendCampaignRequest request) {
        return ResponseEntity.ok(campaigns.send(principal.id(), principal.email(),
                request.title(), request.body(), request.audience(), request.scheduledAt()));
    }

    @GetMapping("/campaigns")
    public ResponseEntity<PagedResponse<CampaignView>> recent(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(campaigns.recent(page, size));
    }

    @GetMapping("/campaigns/{campaignId}")
    public ResponseEntity<CampaignView> detail(@PathVariable UUID campaignId) {
        return ResponseEntity.ok(campaigns.detail(campaignId));
    }

    @GetMapping("/campaigns/{campaignId}/stats")
    public ResponseEntity<CampaignStatsView> stats(@PathVariable UUID campaignId) {
        return ResponseEntity.ok(campaigns.stats(campaignId));
    }

    @PostMapping("/campaigns/{campaignId}/cancel")
    public ResponseEntity<CampaignView> cancel(@AuthenticationPrincipal UserPrincipal principal,
                                               @PathVariable UUID campaignId) {
        return ResponseEntity.ok(campaigns.cancel(principal.id(), principal.email(), campaignId));
    }
}
