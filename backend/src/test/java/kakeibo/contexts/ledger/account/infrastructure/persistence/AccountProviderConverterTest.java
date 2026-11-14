package kakeibo.contexts.ledger.account.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import kakeibo.contexts.ledger.account.domain.AccountProvider;
import org.junit.jupiter.api.Test;

class AccountProviderConverterTest {

    private final AccountProviderConverter converter = new AccountProviderConverter();

    @Test
    void convertsToDatabaseColumn() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToDatabaseColumn(AccountProvider.MUFG)).isEqualTo((short) 101);
        assertThat(converter.convertToDatabaseColumn(AccountProvider.SUICA)).isEqualTo((short) 201);
    }

    @Test
    void convertsToEntityAttribute() {
        assertThat(converter.convertToEntityAttribute(null)).isNull();
        assertThat(converter.convertToEntityAttribute((short) 101)).isEqualTo(AccountProvider.MUFG);
        assertThat(converter.convertToEntityAttribute((short) 201)).isEqualTo(AccountProvider.SUICA);
    }

    @Test
    void convertsToEntityAttributeRejectsUnknownCode() {
        assertThatThrownBy(() -> converter.convertToEntityAttribute((short) 999))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown account provider code: 999");
    }
}
