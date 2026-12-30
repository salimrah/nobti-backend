package ma.nobti.assist.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** Every question to a model, with what it cost and if it helped. Never the question or the answer itself. */
public interface AiCalls {

    enum Result { OK, REFUSED, INVALID, TIMEOUT }

    enum UserAction { ACCEPTED, EDITED, REJECTED }

    /** Of this month. Null for all businesses together. */
    BigDecimal spentThisMonth(UUID providerId);

    /** Counts {@code reservedUsd} from now on, so many questions at once do not pass the limit. */
    UUID begin(AiFeature feature, String model, String promptVersion, UUID providerId, BigDecimal reservedUsd);

    /** @param answer null when there was none; the reserved money then stays counted, because it may cost anyway */
    void end(UUID id, Result result, LanguageModel.Answer answer, long millis);

    /** @param editShare 0 when it was used as it was, 1 when all of it was changed */
    void feedback(UUID id, UUID providerId, UserAction action, double editShare);
}
