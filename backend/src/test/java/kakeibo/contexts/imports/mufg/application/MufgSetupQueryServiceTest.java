package kakeibo.contexts.imports.mufg.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mufg.application.MufgSetupQueryService.MufgSetupInfo;
import kakeibo.contexts.imports.rules.application.BankImportRuleService;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class MufgSetupQueryServiceTest {

    private final AccountQueryService accountQueries = mock(AccountQueryService.class);
    private final BankImportRuleService ruleService = mock(BankImportRuleService.class);
    private final MufgSetupQueryService service =
            new MufgSetupQueryService(accountQueries, ruleService);

    @Test
    void filtersAccountsToMufgProviderAndReportsReadiness() {
        UUID userId = UUID.randomUUID();
        AccountResult mufgAccount =
                new AccountResult(
                        UUID.randomUUID(),
                        userId,
                        "MUFG Main",
                        AccountType.BANK,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        AccountProvider.MUFG);
        AccountResult cashAccount =
                new AccountResult(
                        UUID.randomUUID(),
                        userId,
                        "Cash",
                        AccountType.CASH,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        BigDecimal.ZERO,
                        LocalDate.now(),
                        BigDecimal.ZERO,
                        OffsetDateTime.now(),
                        OffsetDateTime.now(),
                        null);

        when(accountQueries.listByUser(new ListAccountsQuery(userId)))
                .thenReturn(List.of(mufgAccount, cashAccount));
        when(ruleService.listRules(userId, (short) 101)).thenReturn(List.of());
        when(ruleService.listTemplates((short) 101)).thenReturn(List.of());

        MufgSetupInfo setup = service.getSetupInfo(userId);

        assertThat(setup.ready()).isTrue();
        assertThat(setup.eligibleAccounts()).containsExactly(mufgAccount);
    }
}
