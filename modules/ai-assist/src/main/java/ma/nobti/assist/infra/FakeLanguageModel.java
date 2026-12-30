package ma.nobti.assist.infra;

import ma.nobti.assist.domain.LanguageModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** The same invented list for every photo, for development and tests. No real company is chosen yet. */
@Component
@ConditionalOnProperty(name = "assist.model", havingValue = "fake")
public class FakeLanguageModel implements LanguageModel {

    private static final String LIST = """
            {"services":[
            {"name":"Coupe homme","price":80,"minutes":30,"sure":true},
            {"name":"Barbe","price":40,"minutes":null,"sure":true},
            {"name":"حلاقة الأطفال","price":50,"minutes":null,"sure":true},
            {"name":"Coloration","price":null,"minutes":90,"sure":false}]}""";

    @Override
    public String name() {
        return "fake";
    }

    @Override
    public Answer ask(Question question) {
        return new Answer(LIST, 1_500, 200, new BigDecimal("0.004"));
    }
}
