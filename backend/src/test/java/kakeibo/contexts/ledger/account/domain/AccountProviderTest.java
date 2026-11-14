package kakeibo.contexts.ledger.account.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class AccountProviderTest {

    @Test
    void mufgProviderHasCode101AndRequiresBankAndJpy() {
        AccountProvider mufg = AccountProvider.MUFG;
        assertThat(mufg.code()).isEqualTo((short) 101);
        assertThat(mufg.key()).isEqualTo("mufg");
        assertThat(mufg.label()).isEqualTo("MUFG");
        assertThat(mufg.allowedTypes()).containsExactly(AccountType.BANK);
        assertThat(mufg.allowedCurrencies()).containsExactly(Currency.JPY);
        assertThat(mufg.supports(AccountType.BANK, Currency.JPY)).isTrue();
        assertThat(mufg.supports(AccountType.CASH, Currency.JPY)).isFalse();
        assertThat(mufg.supports(AccountType.BANK, Currency.USD)).isFalse();
    }

    @Test
    void catalogMetadataDefinesKnownProviders() {
        assertThat(AccountProvider.fromCode((short) 101)).isEqualTo(AccountProvider.MUFG);
        assertThat(AccountProvider.fromCode((short) 102)).isEqualTo(AccountProvider.SMBC);
        assertThat(AccountProvider.fromCode((short) 103)).isEqualTo(AccountProvider.MIZUHO);
        assertThat(AccountProvider.fromCode((short) 201)).isEqualTo(AccountProvider.SUICA);
        assertThat(AccountProvider.fromCode((short) 202)).isEqualTo(AccountProvider.PAYPAY);
        assertThat(AccountProvider.fromCode((short) 301)).isEqualTo(AccountProvider.PAIDY);

        assertThat(AccountProvider.fromKey("mufg")).isEqualTo(AccountProvider.MUFG);
        assertThat(AccountProvider.fromKey("MUFG")).isEqualTo(AccountProvider.MUFG);
        assertThat(AccountProvider.fromKey("suica")).isEqualTo(AccountProvider.SUICA);
    }

    @Test
    void fromCodeRejectsUnknownCode() {
        assertThatThrownBy(() -> AccountProvider.fromCode((short) 999))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown account provider code: 999");
    }

    @Test
    void fromKeyRejectsUnknownKey() {
        assertThatThrownBy(() -> AccountProvider.fromKey("unknown"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unknown account provider key: unknown");
    }

    @Test
    void walletAccountRejectsMismatchedProviderTypeOrCurrency() {
        UUID userId = UUID.randomUUID();
        assertThatThrownBy(
                        () ->
                                new WalletAccount(
                                        null,
                                        userId,
                                        "Cash MUFG",
                                        AccountType.CASH,
                                        Currency.JPY,
                                        "wallet",
                                        "#0ea5e9",
                                        BigDecimal.ZERO,
                                        LocalDate.now(),
                                        BigDecimal.ZERO,
                                        OffsetDateTime.now(),
                                        OffsetDateTime.now(),
                                        AccountProvider.MUFG))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Provider MUFG does not support account type cash and currency JPY");

        assertThatThrownBy(
                        () ->
                                new WalletAccount(
                                        null,
                                        userId,
                                        "Bank USD MUFG",
                                        AccountType.BANK,
                                        Currency.USD,
                                        "bank",
                                        "#0ea5e9",
                                        BigDecimal.ZERO,
                                        LocalDate.now(),
                                        BigDecimal.ZERO,
                                        OffsetDateTime.now(),
                                        OffsetDateTime.now(),
                                        AccountProvider.MUFG))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Provider MUFG does not support account type bank and currency USD");
    }
}
