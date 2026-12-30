package ma.nobti.assist.application;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import ma.nobti.assist.domain.AiCalls.UserAction;

/** @param editShare 0 when it was used as it was, 1 when all of it was changed */
public record AssistFeedback(@NotNull UserAction action, @DecimalMin("0") @DecimalMax("1") double editShare) {}
