package ma.nobti.shared;

import ma.nobti.shared.domain.Brand;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrandTest {

    @Test
    void codePrefixKeepsOnlyLettersAndDigits() {
        assertThat(new Brand("Nobti", "example.com").codePrefix()).isEqualTo("NOBTI");
        assertThat(new Brand(" Café 24 ", "example.com").codePrefix()).isEqualTo("CAFE24");
        assertThat(new Brand("نوبتي", "example.com").codePrefix()).isEqualTo("CODE");
    }

    @Test
    void codePrefixFitsTheGiftCardColumn() {
        assertThat(new Brand("A very long product name", "example.com").codePrefix()).hasSize(10);
    }

    @Test
    void emptyNameIsRefused() {
        assertThatThrownBy(() -> new Brand(" ", "example.com")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void domainIsOnlyAHostName() {
        assertThat(new Brand("Nobti", "example.com").link("/help")).isEqualTo("https://example.com/help");
        assertThatThrownBy(() -> new Brand("Nobti", "https://example.com"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Brand("Nobti", "")).isInstanceOf(IllegalArgumentException.class);
    }
}
