package kakeibo.api.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import kakeibo.api.contract.accounts.AccountDtos.UpdateAccountRequest;
import kakeibo.api.contract.accounts.AccountTypeDto;
import kakeibo.api.contract.categories.CategoryTypeDto;
import kakeibo.api.contract.common.CurrencyDto;
import kakeibo.api.contract.transactions.TransactionTypeDto;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ApiJsonSerializationContractTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void accountTypeDtoSerializesAndDeserializesExactLowercaseValues() throws Exception {
        assertThat(objectMapper.writeValueAsString(AccountTypeDto.CASH)).isEqualTo("\"cash\"");
        assertThat(objectMapper.writeValueAsString(AccountTypeDto.BANK)).isEqualTo("\"bank\"");
        assertThat(objectMapper.writeValueAsString(AccountTypeDto.CARD)).isEqualTo("\"card\"");
        assertThat(objectMapper.writeValueAsString(AccountTypeDto.EWALLET)).isEqualTo("\"ewallet\"");

        assertThat(objectMapper.readValue("\"cash\"", AccountTypeDto.class))
                .isEqualTo(AccountTypeDto.CASH);
        assertThat(objectMapper.readValue("\"CASH\"", AccountTypeDto.class))
                .isEqualTo(AccountTypeDto.CASH);
        assertThat(objectMapper.readValue("\"bank\"", AccountTypeDto.class))
                .isEqualTo(AccountTypeDto.BANK);
        assertThat(objectMapper.readValue("\"card\"", AccountTypeDto.class))
                .isEqualTo(AccountTypeDto.CARD);
        assertThat(objectMapper.readValue("\"ewallet\"", AccountTypeDto.class))
                .isEqualTo(AccountTypeDto.EWALLET);
    }

    @Test
    void accountTypeDtoRejectsInvalidValuesWithExactMessage() {
        assertThatThrownBy(() -> objectMapper.readValue("\"crypto\"", AccountTypeDto.class))
                .hasMessageContaining("account type must be one of cash, bank, card, ewallet");
    }

    @Test
    void accountPatchTracksAnExplicitNullProviderSeparatelyFromAnOmittedProvider() throws Exception {
        UpdateAccountRequest explicitNull =
                objectMapper.readValue("{\"providerCode\":null}", UpdateAccountRequest.class);
        UpdateAccountRequest omitted = objectMapper.readValue("{}", UpdateAccountRequest.class);

        assertThat(explicitNull.providerCode()).isNull();
        assertThat(explicitNull.providerCodeSpecified()).isTrue();
        assertThat(omitted.providerCodeSpecified()).isFalse();
    }

    @Test
    void categoryTypeDtoSerializesAndDeserializesExactLowercaseValues() throws Exception {
        assertThat(objectMapper.writeValueAsString(CategoryTypeDto.INCOME)).isEqualTo("\"income\"");
        assertThat(objectMapper.writeValueAsString(CategoryTypeDto.EXPENSE)).isEqualTo("\"expense\"");

        assertThat(objectMapper.readValue("\"income\"", CategoryTypeDto.class))
                .isEqualTo(CategoryTypeDto.INCOME);
        assertThat(objectMapper.readValue("\"INCOME\"", CategoryTypeDto.class))
                .isEqualTo(CategoryTypeDto.INCOME);
        assertThat(objectMapper.readValue("\"expense\"", CategoryTypeDto.class))
                .isEqualTo(CategoryTypeDto.EXPENSE);
    }

    @Test
    void categoryTypeDtoRejectsInvalidValuesWithExactMessage() {
        assertThatThrownBy(() -> objectMapper.readValue("\"asset\"", CategoryTypeDto.class))
                .hasMessageContaining("category type must be income or expense");
    }

    @Test
    void currencyDtoSerializesAndDeserializesExactUppercaseValues() throws Exception {
        assertThat(objectMapper.writeValueAsString(CurrencyDto.JPY)).isEqualTo("\"JPY\"");
        assertThat(objectMapper.writeValueAsString(CurrencyDto.USD)).isEqualTo("\"USD\"");
        assertThat(objectMapper.writeValueAsString(CurrencyDto.VND)).isEqualTo("\"VND\"");

        assertThat(objectMapper.readValue("\"JPY\"", CurrencyDto.class)).isEqualTo(CurrencyDto.JPY);
        assertThat(objectMapper.readValue("\"jpy\"", CurrencyDto.class)).isEqualTo(CurrencyDto.JPY);
        assertThat(objectMapper.readValue("\"usd\"", CurrencyDto.class)).isEqualTo(CurrencyDto.USD);
        assertThat(objectMapper.readValue("\"vnd\"", CurrencyDto.class)).isEqualTo(CurrencyDto.VND);
    }

    @Test
    void currencyDtoRejectsInvalidValuesWithExactMessage() {
        assertThatThrownBy(() -> objectMapper.readValue("\"EUR\"", CurrencyDto.class))
                .hasMessageContaining("currency must be one of JPY, USD, VND");
    }

    @Test
    void transactionTypeDtoSerializesAndDeserializesExactLowercaseValues() throws Exception {
        assertThat(objectMapper.writeValueAsString(TransactionTypeDto.INCOME)).isEqualTo("\"income\"");
        assertThat(objectMapper.writeValueAsString(TransactionTypeDto.EXPENSE))
                .isEqualTo("\"expense\"");
        assertThat(objectMapper.writeValueAsString(TransactionTypeDto.TRANSFER))
                .isEqualTo("\"transfer\"");

        assertThat(objectMapper.readValue("\"income\"", TransactionTypeDto.class))
                .isEqualTo(TransactionTypeDto.INCOME);
        assertThat(objectMapper.readValue("\"expense\"", TransactionTypeDto.class))
                .isEqualTo(TransactionTypeDto.EXPENSE);
        assertThat(objectMapper.readValue("\"transfer\"", TransactionTypeDto.class))
                .isEqualTo(TransactionTypeDto.TRANSFER);
    }
}
