package kakeibo.api.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.api.contract.accounts.AccountTypeDto;
import kakeibo.contexts.ledger.account.domain.AccountType;
import org.junit.jupiter.api.Test;

class AccountTypeMapperTest {

    @Test
    void mapsEveryAccountTypeDtoToDomain() {
        assertThat(AccountTypeMapper.toDomain(AccountTypeDto.CASH)).isEqualTo(AccountType.CASH);
        assertThat(AccountTypeMapper.toDomain(AccountTypeDto.BANK)).isEqualTo(AccountType.BANK);
        assertThat(AccountTypeMapper.toDomain(AccountTypeDto.CARD)).isEqualTo(AccountType.CARD);
        assertThat(AccountTypeMapper.toDomain(AccountTypeDto.EWALLET)).isEqualTo(AccountType.EWALLET);
        assertThat(AccountTypeMapper.toDomain(null)).isNull();
    }

    @Test
    void mapsEveryDomainAccountTypeToDto() {
        assertThat(AccountTypeMapper.toDto(AccountType.CASH)).isEqualTo(AccountTypeDto.CASH);
        assertThat(AccountTypeMapper.toDto(AccountType.BANK)).isEqualTo(AccountTypeDto.BANK);
        assertThat(AccountTypeMapper.toDto(AccountType.CARD)).isEqualTo(AccountTypeDto.CARD);
        assertThat(AccountTypeMapper.toDto(AccountType.EWALLET)).isEqualTo(AccountTypeDto.EWALLET);
        assertThat(AccountTypeMapper.toDto(null)).isNull();
    }
}
