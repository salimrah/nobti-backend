package ma.nobti.assist;

import ma.nobti.assist.application.AssistFeedback;
import ma.nobti.assist.application.PriceListService;
import ma.nobti.assist.domain.AiCalls;
import ma.nobti.assist.domain.AiCalls.Result;
import ma.nobti.assist.domain.FeatureSwitch;
import ma.nobti.assist.domain.LanguageModel;
import ma.nobti.assist.domain.LanguageModel.Answer;
import ma.nobti.assist.domain.ModelProblem;
import ma.nobti.payment.domain.port.ProviderLookupPort;
import ma.nobti.shared.domain.exception.DomainException;
import ma.nobti.shared.domain.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PriceListServiceTest {

    private final UUID owner = UUID.randomUUID();
    private final UUID salon = UUID.randomUUID();
    private final UUID call = UUID.randomUUID();
    private final LanguageModel model = mock(LanguageModel.class);
    private final AiCalls calls = mock(AiCalls.class);
    private final FeatureSwitch switches = mock(FeatureSwitch.class);
    private final ProviderLookupPort businesses = mock(ProviderLookupPort.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<LanguageModel> models = mock(ObjectProvider.class);
    private final PriceListService service = new PriceListService(models, calls, switches, businesses,
            BigDecimal.ONE, BigDecimal.TEN);

    @BeforeEach
    void everythingIsOn() {
        when(models.getIfAvailable()).thenReturn(model);
        when(models.getObject()).thenReturn(model);
        when(model.name()).thenReturn("test");
        when(switches.isOn(any())).thenReturn(true);
        when(calls.spentThisMonth(any())).thenReturn(BigDecimal.ZERO);
        when(calls.begin(any(), any(), any(), any(), any())).thenReturn(call);
        when(businesses.findProviderIdByUserId(owner)).thenReturn(Optional.of(salon));
    }

    private static Answer answer(String json) {
        return new Answer(json, 10, 20, new BigDecimal("0.01"));
    }

    private void refusedWith(ErrorCode code) {
        assertThatThrownBy(() -> service.read(owner, PhotoTest.jpeg(20, 10)))
                .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test
    void suggestsAndCountsTheCost() {
        Answer list = answer("{\"services\":[{\"name\":\"Barbe\",\"price\":40,\"minutes\":null,\"sure\":true}]}");
        when(model.ask(any())).thenReturn(list);

        var suggestion = service.read(owner, PhotoTest.jpeg(20, 10));

        assertThat(suggestion.id()).isEqualTo(call);
        assertThat(suggestion.services()).hasSize(1);
        verify(calls).end(eq(call), eq(Result.OK), eq(list), anyLong());
    }

    @Test
    void aStrangeAnswerNeverReachesTheApp() {
        Answer strange = answer("Sure! Here you go");
        when(model.ask(any())).thenReturn(strange);
        refusedWith(ErrorCode.AI_NO_ANSWER);
        verify(calls).end(eq(call), eq(Result.INVALID), eq(strange), anyLong());
    }

    @Test
    void aModelThatDoesNotAnswerIsCounted() {
        when(model.ask(any())).thenThrow(new ModelProblem(ModelProblem.Kind.TIMEOUT, null));
        refusedWith(ErrorCode.AI_NO_ANSWER);
        verify(calls).end(eq(call), eq(Result.TIMEOUT), isNull(), anyLong());
    }

    @Test
    void atTheLimitItIsNotOffered() {
        for (UUID full : new UUID[]{salon, null}) {
            when(calls.spentThisMonth(any())).thenReturn(BigDecimal.ZERO);
            when(calls.spentThisMonth(full)).thenReturn(full == null ? BigDecimal.TEN : BigDecimal.ONE);
            assertThat(service.options(owner).priceList()).isFalse();
            refusedWith(ErrorCode.AI_NOT_AVAILABLE);
        }
        verify(model, never()).ask(any());
    }

    @Test
    void offOrWithoutAModelItIsNotOffered() {
        assertThat(service.options(owner).priceList()).isTrue();
        when(switches.isOn(any())).thenReturn(false);
        assertThat(service.options(owner).priceList()).isFalse();
        refusedWith(ErrorCode.AI_NOT_AVAILABLE);

        when(switches.isOn(any())).thenReturn(true);
        when(models.getIfAvailable()).thenReturn(null);
        assertThat(service.options(owner).priceList()).isFalse();
    }

    @Test
    void whatIsNoPhotoCostsNothing() {
        assertThatThrownBy(() -> service.read(owner, new byte[]{1, 2, 3})).isInstanceOf(IllegalArgumentException.class);
        verify(calls, never()).begin(any(), any(), any(), any(), any());
    }

    @Test
    void feedbackBelongsToTheOwnBusiness() {
        service.feedback(owner, call, new AssistFeedback(AiCalls.UserAction.EDITED, 0.25));
        verify(calls).feedback(call, salon, AiCalls.UserAction.EDITED, 0.25);
    }
}
