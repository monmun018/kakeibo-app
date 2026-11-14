package kakeibo.contexts.imports.domain.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BankSourceModeTest {

    @Test
    void modesHaveExplicitCodesAndValues() {
        assertThat(BankSourceMode.STRICT.code()).isEqualTo((short) 1);
        assertThat(BankSourceMode.STRICT.value()).isEqualTo("STRICT");

        assertThat(BankSourceMode.FLEXIBLE.code()).isEqualTo((short) 2);
        assertThat(BankSourceMode.FLEXIBLE.value()).isEqualTo("FLEXIBLE");
    }

    @Test
    void fromCodeResolvesCorrectMode() {
        assertThat(BankSourceMode.fromCode((short) 1)).isEqualTo(BankSourceMode.STRICT);
        assertThat(BankSourceMode.fromCode((short) 2)).isEqualTo(BankSourceMode.FLEXIBLE);
    }

    @Test
    void fromCodeRejectsUnknownCode() {
        assertThatThrownBy(() -> BankSourceMode.fromCode((short) 99))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown bank source mode code: 99");
    }

    @Test
    void fromValueResolvesCaseInsensitive() {
        assertThat(BankSourceMode.fromValue("STRICT")).isEqualTo(BankSourceMode.STRICT);
        assertThat(BankSourceMode.fromValue("strict")).isEqualTo(BankSourceMode.STRICT);
        assertThat(BankSourceMode.fromValue("FLEXIBLE")).isEqualTo(BankSourceMode.FLEXIBLE);
        assertThat(BankSourceMode.fromValue("flexible")).isEqualTo(BankSourceMode.FLEXIBLE);
    }

    @Test
    void fromValueRejectsUnknownValue() {
        assertThatThrownBy(() -> BankSourceMode.fromValue("INVALID"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown bank source mode: INVALID");
    }
}
