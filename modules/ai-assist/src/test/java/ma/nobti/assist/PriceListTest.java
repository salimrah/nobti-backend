package ma.nobti.assist;

import ma.nobti.assist.domain.PriceList;
import ma.nobti.assist.domain.SuggestedService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class PriceListTest {

    private static List<SuggestedService> read(String rows) {
        return PriceList.read("{\"services\":[" + rows + "]}").orElseThrow();
    }

    private static String row(String name, String price, String minutes) {
        return "{\"name\":\"%s\",\"price\":%s,\"minutes\":%s,\"sure\":true}".formatted(name, price, minutes);
    }

    @Test
    void readsWhatTheListSays() {
        SuggestedService cut = read(row("  Coupe\\n homme ", "80.5", "30")).getFirst();

        assertThat(cut.name()).isEqualTo("Coupe homme");
        assertThat(cut.price()).isEqualByComparingTo("80.50");
        assertThat(cut.minutes()).isEqualTo(30);
        assertThat(cut.sure()).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Here is your list!", "[]", "{\"services\":\"none\"}", "{\"services\":", "null"})
    void anythingElseIsNoAnswer(String answer) {
        assertThat(PriceList.read(answer)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-5", "0", "99999999", "\"80\"", "null", "true"})
    void aStrangePriceIsLeftOpen(String price) {
        SuggestedService service = read(row("Barbe", price, "30")).getFirst();
        assertThat(service.price()).isNull();
        assertThat(service.sure()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "100000", "2.5", "\"30\""})
    void aStrangeLengthIsLeftOpen(String minutes) {
        assertThat(read(row("Barbe", "40", minutes)).getFirst().minutes()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "Tel 06 12 34 56 78", "me@example.com", "www.example.com", "https://example.com"})
    void contactsAndEmptyNamesAreNoServices(String name) {
        assertThat(read(row(name, "40", "30"))).isEmpty();
        assertThat(read("{\"name\":7},\"text\",null")).isEmpty();
        assertThat(read(row("x".repeat(101), "40", "30"))).isEmpty();
    }

    @Test
    void repeatsAndEndlessListsAreCut() {
        assertThat(read(row("Barbe", "40", "30") + "," + row("BARBE", "40", "30"))).hasSize(1);
        assertThat(read(IntStream.range(0, 200).mapToObj(i -> row("Service " + i, "40", "30"))
                .collect(Collectors.joining(",")))).hasSize(60);
    }
}
