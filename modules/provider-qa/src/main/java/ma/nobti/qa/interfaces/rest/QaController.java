package ma.nobti.qa.interfaces.rest;

import org.springframework.web.server.ResponseStatusException;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import jakarta.validation.Valid;
import ma.nobti.qa.application.dto.AnswerQuestionRequest;
import ma.nobti.qa.application.dto.AskQuestionRequest;
import ma.nobti.qa.application.dto.QuestionResponse;
import ma.nobti.qa.application.service.QaApplicationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class QaController {

    private final QaApplicationService qaService;
    private final ProviderLookupPort providerLookup;

    public QaController(QaApplicationService qaService, ProviderLookupPort providerLookup) {
        this.providerLookup = providerLookup;
        this.qaService = qaService;
    }

    @PostMapping("/providers/{id}/questions")
    public ResponseEntity<QuestionResponse> askQuestion(
            @AuthenticationPrincipal(expression = "id") UUID userId,
            @PathVariable("id") UUID providerId,
            @Valid @RequestBody AskQuestionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(qaService.askQuestion(providerId, userId, request));
    }

    @PostMapping("/questions/{id}/answer")
    public ResponseEntity<QuestionResponse> answerQuestion(
            @AuthenticationPrincipal(expression = "id") UUID userId,
            @PathVariable("id") UUID questionId,
            @Valid @RequestBody AnswerQuestionRequest request) {
        UUID providerId = providerLookup.findProviderIdByUserId(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No provider profile found"));
        return ResponseEntity.ok(qaService.answerQuestion(providerId, questionId, request));
    }

    @GetMapping("/providers/{id}/questions")
    public ResponseEntity<List<QuestionResponse>> getQuestions(
            @PathVariable("id") UUID providerId) {
        return ResponseEntity.ok(qaService.getQuestionsForProvider(providerId));
    }
}
