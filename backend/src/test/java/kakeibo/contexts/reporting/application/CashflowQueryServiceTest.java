package kakeibo.contexts.reporting.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository.ReadTransactionRow;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CashflowQueryServiceTest {

    @Mock private TransactionQueryRepository transactionReadPort;
    @Mock private IdentityUserDirectory identityUserDirectory;
    @Mock private FxConversionService fxConversionService;

    @InjectMocks private CashflowQueryService cashflowQueryService;

    @Test
    void cashflowRange_generatesGapFilledDailyCashflow() {
        UUID userId = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 8, 1);
        LocalDate to = LocalDate.of(2026, 8, 3);
        OffsetDateTime now = OffsetDateTime.parse("2026-08-01T09:00:00Z");

        ReadTransactionRow incomeRow =
                new ReadTransactionRow(
                        UUID.randomUUID(),
                        userId,
                        UUID.randomUUID(),
                        null,
                        null,
                        TransactionType.INCOME,
                        new BigDecimal("1000"),
                        Currency.JPY,
                        from,
                        null,
                        null,
                        "posted",
                        now,
                        now);

        IdentityUserDirectory.IdentityUserView userView =
                new IdentityUserDirectory.IdentityUserView(userId, "JPY");

        when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.of(userView));
        when(fxConversionService.convert(any(BigDecimal.class), eq("JPY"), eq("JPY")))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionReadPort.findForCalendar(userId, from, to, null, null, null))
                .thenReturn(List.of(incomeRow));

        CashflowRangeResult result = cashflowQueryService.cashflowRange(userId, from, to);

        assertThat(result.baseCurrency()).isEqualTo("JPY");
        assertThat(result.days()).hasSize(3);
        assertThat(result.days().get(0).income()).isEqualByComparingTo("1000");
        assertThat(result.days().get(1).income()).isEqualByComparingTo("0");
        assertThat(result.days().get(2).income()).isEqualByComparingTo("0");
    }

    @Test
    void cashflowRange_excludesConvertedDeletionTransfers() {
        UUID userId = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 8, 1);
        OffsetDateTime now = OffsetDateTime.parse("2026-08-01T09:00:00Z");

        ReadTransactionRow convertedRow =
                new ReadTransactionRow(
                        UUID.randomUUID(),
                        userId,
                        UUID.randomUUID(),
                        null,
                        null,
                        TransactionType.INCOME,
                        new BigDecimal("500000"),
                        Currency.JPY,
                        date,
                        null,
                        null,
                        "posted",
                        now,
                        now,
                        null,
                        "account_deletion_transfer",
                        UUID.randomUUID(),
                        "Deleted Account",
                        "in",
                        UUID.randomUUID(),
                        now);

        IdentityUserDirectory.IdentityUserView userView =
                new IdentityUserDirectory.IdentityUserView(userId, "JPY");

        when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.of(userView));
        when(transactionReadPort.findForCalendar(userId, date, date, null, null, null))
                .thenReturn(List.of(convertedRow));

        CashflowRangeResult result = cashflowQueryService.cashflowRange(userId, date, date);

        assertThat(result.days()).hasSize(1);
        assertThat(result.days().getFirst().income()).isEqualByComparingTo("0");
        assertThat(result.days().getFirst().expense()).isEqualByComparingTo("0");
    }
}
