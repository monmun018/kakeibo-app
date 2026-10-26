package kakeibo.contexts.ledger.finance.infrastructure;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.ledger.finance.application.FinanceRepository;
import kakeibo.contexts.ledger.finance.application.FinancialBackupPort;
import kakeibo.contexts.ledger.finance.domain.FinanceBook;
import kakeibo.platform.id.UuidGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

class FinancialBackupAdapterTest {
  @Test
  void rejectsPrincipalWhoseCashAmountOrProtectedLinkDoesNotMatch() {
    UUID user = UUID.randomUUID(),
        account = UUID.randomUUID(),
        tx = UUID.randomUUID(),
        op = UUID.randomUUID();
    var repo = mock(FinanceRepository.class);
    when(repo.load(any(), eq(true)))
        .thenReturn(new FinanceRepository.BookState(0, FinanceBook.empty()));
    when(repo.facts(user))
        .thenReturn(
            List.of(
                new FinanceRepository.Fact(
                    tx,
                    account,
                    null,
                    null,
                    "loan_drawdown",
                    new BigDecimal("999"),
                    "JPY",
                    LocalDate.of(2026, 10, 26),
                    null,
                    null,
                    "posted",
                    "regular",
                    OffsetDateTime.now(),
                    OffsetDateTime.now(),
                    0,
                    null,
                    false)));
    var loan =
        new FinanceBook.Loan(
            op,
            "Friend",
            "borrow",
            "JPY",
            LocalDate.of(2026, 10, 26),
            null,
            BigDecimal.ZERO,
            List.of(
                new FinanceBook.LoanEvent(
                    op, "draw", new BigDecimal("1000"), tx, LocalDate.of(2026, 10, 26), false)),
            false);
    var receipt =
        new FinanceRepository.Receipt(
            op, "key", "hash", "create_loan", op, 1, List.of(tx), null, OffsetDateTime.now());
    var archive =
        new FinancialBackupPort.Archive(
            new FinanceBook(List.of(loan), List.of(), List.of(), List.of()),
            List.of(receipt),
            List.of(new FinancialBackupPort.Link(tx, op)));
    var adapter =
        new FinancialBackupAdapter(
            repo, mock(JdbcTemplate.class), new ObjectMapper(), new UuidGenerator());
    assertThatThrownBy(
            () ->
                adapter.restore(user, archive, Map.of(account, account), Map.of(tx, tx), Map.of()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Financial backup");
    verify(repo, never()).save(any(), anyLong(), any());
  }
}
