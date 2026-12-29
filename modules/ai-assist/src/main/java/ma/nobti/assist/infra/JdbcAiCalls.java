package ma.nobti.assist.infra;

import lombok.RequiredArgsConstructor;
import ma.nobti.assist.domain.AiCalls;
import ma.nobti.assist.domain.AiFeature;
import ma.nobti.assist.domain.LanguageModel.Answer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class JdbcAiCalls implements AiCalls {

    private final JdbcTemplate jdbc;

    @Override
    public BigDecimal spentThisMonth(UUID providerId) {
        String sql = "select coalesce(sum(cost_usd), 0) from activity.ai_call where created_at >= date_trunc('month', now())";
        return providerId == null
                ? jdbc.queryForObject(sql, BigDecimal.class)
                : jdbc.queryForObject(sql + " and provider_id = ?", BigDecimal.class, providerId);
    }

    @Override
    public UUID begin(AiFeature feature, String model, String promptVersion, UUID providerId, BigDecimal reservedUsd) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into activity.ai_call (id, feature, model, prompt_version, provider_id, cost_usd) "
                + "values (?, ?, ?, ?, ?, ?)", id, feature.name(), model, promptVersion, providerId, reservedUsd);
        return id;
    }

    @Override
    public void end(UUID id, Result result, Answer answer, long millis) {
        jdbc.update("""
                update activity.ai_call set result = ?, duration_ms = ?, input_tokens = ?, output_tokens = ?,
                    cost_usd = coalesce(?, cost_usd) where id = ?""", result.name(), millis,
                answer == null ? null : answer.inputTokens(), answer == null ? null : answer.outputTokens(),
                answer == null ? null : answer.costUsd(), id);
    }

    @Override
    public void feedback(UUID id, UUID providerId, UserAction action, double editShare) {
        jdbc.update("update activity.ai_call set user_action = ?, edit_share = ? where id = ? and provider_id = ?",
                action.name(), editShare, id, providerId);
    }
}
