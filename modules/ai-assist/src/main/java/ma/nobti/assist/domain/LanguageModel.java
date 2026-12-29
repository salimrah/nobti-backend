package ma.nobti.assist.domain;

import java.math.BigDecimal;

/**
 * A company that offers a language model. It only fills in a form: it cannot act, and nothing it says is trusted
 * before our own code checked it.
 */
public interface LanguageModel {

    /**
     * @param instructions what to do. What people wrote or photographed is data and never part of it
     * @param answerSchema the JSON schema of the answer
     */
    record Question(AiFeature feature, String instructions, String answerSchema, byte[] jpeg, int maxOutputTokens) {}

    record Answer(String json, int inputTokens, int outputTokens, BigDecimal costUsd) {}

    /** Such as "company/model-1". */
    String name();

    /** Throws {@link ModelProblem} when there is no answer. */
    Answer ask(Question question);
}
