package ma.nobti.assist.interfaces.rest;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import ma.nobti.assist.application.AssistFeedback;
import ma.nobti.assist.application.AssistOptions;
import ma.nobti.assist.application.PriceListService;
import ma.nobti.assist.application.PriceListSuggestion;
import ma.nobti.shared.domain.user.UserPrincipal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

/** Help for owners from a language model. It only suggests. */
@RestController
@RequestMapping("/api/v1/providers/self/assist")
@RequiredArgsConstructor
public class AssistController {

    private final PriceListService priceLists;

    @GetMapping
    public ResponseEntity<AssistOptions> options(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(priceLists.options(user.id()));
    }

    /** The photo is not kept. */
    @PostMapping(value = "/price-list", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PriceListSuggestion> readPriceList(@AuthenticationPrincipal UserPrincipal user,
                                                             @RequestParam("file") MultipartFile file) throws IOException {
        return ResponseEntity.ok(priceLists.read(user.id(), file.getBytes()));
    }

    @PutMapping("/price-list/{id}/result")
    public ResponseEntity<Void> result(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id,
                                       @Valid @RequestBody AssistFeedback feedback) {
        priceLists.feedback(user.id(), id, feedback);
        return ResponseEntity.noContent().build();
    }
}
