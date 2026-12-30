package ma.nobti.activity.interfaces.rest;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.application.DataOverview;
import ma.nobti.activity.application.DataService;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/data")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminDataController {

    private final DataService data;

    @GetMapping
    public ResponseEntity<DataOverview> overview() {
        return ResponseEntity.ok(data.overview());
    }

    @PostMapping("/checks")
    public ResponseEntity<DataOverview> check(@AuthenticationPrincipal UserPrincipal admin) {
        return ResponseEntity.ok(data.check(admin.id()));
    }

    /** Takes a while, so it goes on after the answer. */
    @PostMapping("/rebuild")
    public ResponseEntity<Void> rebuild(@AuthenticationPrincipal UserPrincipal admin) {
        data.rebuild(admin.id());
        return ResponseEntity.accepted().build();
    }

    @PutMapping("/test-businesses/{providerId}")
    public ResponseEntity<DataOverview> mark(@AuthenticationPrincipal UserPrincipal admin, @PathVariable UUID providerId) {
        return ResponseEntity.ok(data.markTest(admin.id(), providerId, true));
    }

    @DeleteMapping("/test-businesses/{providerId}")
    public ResponseEntity<DataOverview> unmark(@AuthenticationPrincipal UserPrincipal admin, @PathVariable UUID providerId) {
        return ResponseEntity.ok(data.markTest(admin.id(), providerId, false));
    }
}
