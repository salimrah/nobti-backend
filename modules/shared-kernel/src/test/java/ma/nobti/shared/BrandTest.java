package ma.nobti.shared;

import ma.nobti.shared.domain.Brand;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrandTest {

    @Test
    void codePrefixKeepsOnlyLettersAndDigits() {
        assertThat(new Brand("Nobti").codePrefix()).isEqualTo("NOBTI");
        assertThat(new Brand(" Café 24 ").codePrefix()).isEqualTo("CAFE24");
        assertThat(new Brand("نوبتي").codePrefix()).isEqualTo("CODE");
    }

    @Test
    void codePrefixFitsTheGiftCardColumn() {
        assertThat(new Brand("A very long product name").codePrefix()).hasSize(10);
    }

    @Test
    void emptyNameIsRefused() {
        assertThatThrownBy(() -> new Brand(" ")).isInstanceOf(IllegalArgumentException.class);
    }
}
