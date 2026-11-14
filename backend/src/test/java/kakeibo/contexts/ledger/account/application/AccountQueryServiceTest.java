package kakeibo.contexts.ledger.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountQueryServiceTest {
    @Mock private AccountRepository accounts;
    @InjectMocks private AccountQueryService accountQueries;

    @Test
    void exposesListByUserQueryEntryPoint() throws NoSuchMethodException {
        assertThat(AccountQueryService.class.getDeclaredMethod("listByUser", ListAccountsQuery.class))
                .isNotNull();
    }

    @Test
    void listByUserReturnsOwnedAccounts() {
        UUID accountId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        WalletAccount account =
                new WalletAccount(
                        accountId,
                        userId,
                        "Cash",
                        AccountType.CASH,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.of(2026, 8, 1),
                        BigDecimal.TEN,
                        OffsetDateTime.parse("2026-08-01T00:00:00Z"),
                        OffsetDateTime.parse("2026-08-01T00:00:00Z"));
        when(accounts.findByUserId(userId)).thenReturn(List.of(account));

        List<AccountQueryService.AccountResult> results =
                accountQueries.listByUser(new ListAccountsQuery(userId));

        assertThat(results).hasSize(1);
        AccountQueryService.AccountResult result = results.getFirst();
        assertThat(result.id()).isEqualTo(accountId);
        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.name()).isEqualTo("Cash");
        assertThat(result.type()).isEqualTo(AccountType.CASH);
        assertThat(result.currency()).isEqualTo(Currency.JPY);
        assertThat(result.currentBalance()).isEqualByComparingTo("10");
    }
}
