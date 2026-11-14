package kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NetWorthQueryServiceTest {

    @Mock private AccountQueryService accountQueries;
    @Mock private IdentityUserDirectory identityUserDirectory;
    @Mock private FxConversionService fxConversionService;

    @InjectMocks private NetWorthQueryService netWorthQueryService;

    @Test
    void netWorth_calculatesTotalInUserBaseCurrency() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        AccountResult account =
                new AccountResult(
                        accountId,
                        userId,
                        "Bank Account",
                        AccountType.BANK,
                        Currency.JPY,
                        "icon",
                        "color",
                        new BigDecimal("50000"),
                        null,
                        new BigDecimal("50000"),
                        null,
                        null);

        IdentityUserDirectory.IdentityUserView userView =
                new IdentityUserDirectory.IdentityUserView(userId, "JPY");

        when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.of(userView));
        when(fxConversionService.convert(any(BigDecimal.class), eq("JPY"), eq("JPY")))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(accountQueries.listByUser(any())).thenReturn(List.of(account));

        NetWorthResult result = netWorthQueryService.netWorth(userId);

        assertThat(result.baseCurrency()).isEqualTo("JPY");
        assertThat(result.total()).isEqualByComparingTo("50000");
        assertThat(result.accounts()).hasSize(1);
        assertThat(result.accounts().getFirst().name()).isEqualTo("Bank Account");
    }
}
