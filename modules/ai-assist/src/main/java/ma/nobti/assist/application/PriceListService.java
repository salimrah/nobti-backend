package ma.nobti.assist.application;

import ma.nobti.assist.domain.AiCalls;
import ma.nobti.assist.domain.AiCalls.Result;
import ma.nobti.assist.domain.AiFeature;
import ma.nobti.assist.domain.FeatureSwitch;
import ma.nobti.assist.domain.LanguageModel;
import ma.nobti.assist.domain.LanguageModel.Answer;
import ma.nobti.assist.domain.LanguageModel.Question;
import ma.nobti.assist.domain.ModelProblem;
import ma.nobti.assist.domain.Photo;
import ma.nobti.assist.domain.PriceList;
import ma.nobti.assist.domain.SuggestedService;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import ma.nobti.shared.domain.exception.BusinessException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Suggests services from a photo. It has no transaction, because a model can take half a minute. */
@Service
public class PriceListService {

    private static final AiFeature FEATURE = AiFeature.PRICE_LIST;
    private static final int MOST_TOKENS = 4_000;
    /** More than one photo should ever cost. */
    static final BigDecimal RESERVED_USD = new BigDecimal("0.05");

    private final ObjectProvider<LanguageModel> models;
    private final AiCalls calls;
    private final FeatureSwitch switches;
    private final ProviderLookupPort businesses;
    private final BigDecimal limitPerBusiness;
    private final BigDecimal limitForAll;

    public PriceListService(ObjectProvider<LanguageModel> models, AiCalls calls, FeatureSwitch switches,
                            ProviderLookupPort businesses,
                            @Value("${assist.monthly-usd-per-business:1}") BigDecimal limitPerBusiness,
                            @Value("${assist.monthly-usd:50}") BigDecimal limitForAll) {
        this.models = models;
        this.calls = calls;
        this.switches = switches;
        this.businesses = businesses;
        this.limitPerBusiness = limitPerBusiness;
        this.limitForAll = limitForAll;
    }

    public AssistOptions options(UUID userId) {
        return new AssistOptions(isAvailable(businessOf(userId)));
    }

    public PriceListSuggestion read(UUID userId, byte[] file) {
        UUID providerId = businessOf(userId);
        if (!isAvailable(providerId)) {
            throw new BusinessException(ErrorCode.AI_NOT_AVAILABLE);
        }
        byte[] photo = Photo.clean(file)
                .orElseThrow(() -> new IllegalArgumentException("Unsupported photo. Send a JPEG or PNG."));
        LanguageModel model = models.getObject();
        UUID id = calls.begin(FEATURE, model.name(), PriceList.PROMPT_VERSION, providerId, RESERVED_USD);
        long began = System.nanoTime();
        Answer answer;
        try {
            answer = model.ask(new Question(FEATURE, PriceList.INSTRUCTIONS, PriceList.ANSWER_SCHEMA, photo, MOST_TOKENS));
        } catch (ModelProblem e) {
            calls.end(id, e.kind() == ModelProblem.Kind.REFUSED ? Result.REFUSED : Result.TIMEOUT, null, millis(began));
            throw new BusinessException(ErrorCode.AI_NO_ANSWER);
        }
        Optional<List<SuggestedService>> services = PriceList.read(answer.json());
        calls.end(id, services.isPresent() ? Result.OK : Result.INVALID, answer, millis(began));
        return new PriceListSuggestion(id,
                services.orElseThrow(() -> new BusinessException(ErrorCode.AI_NO_ANSWER)));
    }

    public void feedback(UUID userId, UUID id, AssistFeedback feedback) {
        calls.feedback(id, businessOf(userId), feedback.action(), feedback.editShare());
    }

    private boolean isAvailable(UUID providerId) {
        return models.getIfAvailable() != null && switches.isOn(FEATURE)
                && hasRoom(calls.spentThisMonth(providerId), limitPerBusiness)
                && hasRoom(calls.spentThisMonth(null), limitForAll);
    }

    private static boolean hasRoom(BigDecimal spent, BigDecimal limit) {
        return spent.add(RESERVED_USD).compareTo(limit) <= 0;
    }

    private UUID businessOf(UUID userId) {
        return businesses.findProviderIdByUserId(userId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PROVIDER_NOT_FOUND, "Provider profile not found"));
    }

    private static long millis(long began) {
        return (System.nanoTime() - began) / 1_000_000;
    }
}
