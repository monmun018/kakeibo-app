package kakeibo.api.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.api.contract.common.CurrencyDto;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class CurrencyMapperTest {

    @Test
    void mapsEveryCurrencyDtoToDomain() {
        assertThat(CurrencyMapper.toDomain(CurrencyDto.JPY)).isEqualTo(Currency.JPY);
        assertThat(CurrencyMapper.toDomain(CurrencyDto.USD)).isEqualTo(Currency.USD);
        assertThat(CurrencyMapper.toDomain(CurrencyDto.VND)).isEqualTo(Currency.VND);
        assertThat(CurrencyMapper.toDomain(null)).isNull();
    }

    @Test
    void mapsEveryDomainCurrencyToDto() {
        assertThat(CurrencyMapper.toDto(Currency.JPY)).isEqualTo(CurrencyDto.JPY);
        assertThat(CurrencyMapper.toDto(Currency.USD)).isEqualTo(CurrencyDto.USD);
        assertThat(CurrencyMapper.toDto(Currency.VND)).isEqualTo(CurrencyDto.VND);
        assertThat(CurrencyMapper.toDto(null)).isNull();
    }
}
