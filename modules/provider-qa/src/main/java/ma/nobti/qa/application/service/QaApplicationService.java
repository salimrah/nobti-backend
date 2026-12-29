package ma.nobti.qa.application.service;

import ma.nobti.qa.application.dto.AnswerQuestionRequest;
import ma.nobti.qa.application.dto.AskQuestionRequest;
import ma.nobti.qa.application.dto.QuestionResponse;
import ma.nobti.qa.domain.event.QuestionAskedEvent;
import ma.nobti.qa.domain.model.ProviderQuestion;
import ma.nobti.qa.domain.port.ProviderQuestionRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.event.EventBus;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class QaApplicationService {

    private final ProviderQuestionRepository questionRepository;
    private final EventBus eventBus;
    private final ActivityLog activity;

    public QaApplicationService(ProviderQuestionRepository questionRepository, EventBus eventBus, ActivityLog activity) {
        this.questionRepository = questionRepository;
        this.eventBus = eventBus;
        this.activity = activity;
    }

    @Transactional
    public QuestionResponse askQuestion(UUID providerId, UUID userId, AskQuestionRequest request) {
        ProviderQuestion question = new ProviderQuestion(providerId, userId, request.question());
        questionRepository.save(question);

        eventBus.publish(new QuestionAskedEvent(question.getId(), providerId, userId));
        activity.record(ActivityEvent.of(ActivityName.QUESTION_ASKED, providerId, userId, null));

        return toResponse(question);
    }

    @Transactional
    public QuestionResponse answerQuestion(UUID providerId, UUID questionId, AnswerQuestionRequest request) {
        ProviderQuestion question = questionRepository.findByIdAndProviderId(questionId, providerId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.QUESTION_NOT_FOUND, "Question not found"));

        if (question.isAnswered()) {
            throw new IllegalStateException("Question has already been answered");
        }

        question.answer(request.answer());
        questionRepository.save(question);
        activity.record(ActivityEvent.of(ActivityName.QUESTION_ANSWERED, providerId, null, null)
                .with("minutes", Duration.between(question.getCreatedAt(), Instant.now()).toMinutes()));

        return toResponse(question);
    }

    @Transactional(readOnly = true)
    public List<QuestionResponse> getQuestionsForProvider(UUID providerId) {
        return questionRepository.findByProviderIdOrderByCreatedAtDesc(providerId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private QuestionResponse toResponse(ProviderQuestion q) {
        return new QuestionResponse(
                q.getId().toString(),
                q.getProviderId().toString(),
                q.getUserId().toString(),
                q.getQuestion(),
                q.getAnswer(),
                q.getAnsweredAt(),
                q.getCreatedAt(),
                q.isAnswered()
        );
    }
}
