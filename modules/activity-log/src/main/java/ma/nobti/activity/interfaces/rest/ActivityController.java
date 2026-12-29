package ma.nobti.activity.interfaces.rest;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.nobti.activity.application.AppActivityRequest;
import ma.nobti.activity.application.AppActivityService;
import ma.nobti.activity.application.AppPermission;
import ma.nobti.activity.application.AppPermissionRequest;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/activity")
@RequiredArgsConstructor
public class ActivityController {

    private final AppActivityService service;

    @GetMapping("/permission")
    public ResponseEntity<AppPermission> permission(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(service.permission(user.id()));
    }

    @PutMapping("/permission")
    public ResponseEntity<AppPermission> change(@AuthenticationPrincipal UserPrincipal user,
                                                @Valid @RequestBody AppPermissionRequest request) {
        return ResponseEntity.ok(service.change(user.id(), request.granted(), request.version()));
    }

    /** Without permission this stores nothing and says nothing about it. */
    @PostMapping
    public ResponseEntity<Void> save(@AuthenticationPrincipal UserPrincipal user,
                                     @Valid @RequestBody AppActivityRequest request) {
        service.save(user.id(), request);
        return ResponseEntity.noContent().build();
    }
}
