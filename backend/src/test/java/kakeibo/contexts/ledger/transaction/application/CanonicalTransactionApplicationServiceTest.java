package kakeibo.contexts.ledger.transaction.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.port.AccountCurrentBalancePort;
import kakeibo.contexts.ledger.transaction.application.port.CanonicalTransactionPort;
import kakeibo.contexts.ledger.transaction.application.port.CanonicalTransactionPort.StoredTransaction;
import kakeibo.contexts.ledger.transaction.application.port.TransactionAccountPort;
import kakeibo.contexts.ledger.transaction.application.port.TransactionCategoryPort;
import kakeibo.contexts.ledger.transaction.application.port.TransactionDeletionOutboxPort;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class CanonicalTransactionApplicationServiceTest {

  @Test
  void deleteEntryAppendsTheLedgerDeletionEventForTheSoftDeletedTransaction() {
    UUID userId = UUID.randomUUID();
    StoredTransaction active = activeTransaction(userId);
    CanonicalTransactionPort transactions = mock(CanonicalTransactionPort.class);
    when(transactions.findActiveById(userId, active.id())).thenReturn(Optional.of(active));
    when(transactions.update(org.mockito.ArgumentMatchers.any()))
        .thenAnswer(call -> call.getArgument(0));
    List<TransactionDeletedV1> events = new ArrayList<>();
    TransactionDeletionOutboxPort outbox = events::add;

    new CanonicalTransactionApplicationService(
            mock(TransactionAccountPort.class),
            mock(TransactionCategoryPort.class),
            transactions,
            mock(AccountCurrentBalancePort.class),
            mock(TransactionCommandPort.class),
            outbox)
        .deleteEntry(new DeleteEntryCommand(userId, "delete-command", active.id()));

    assertThat(events)
        .singleElement()
        .satisfies(event -> assertThat(event.transactionId()).isEqualTo(active.id()));
  }

  private static StoredTransaction activeTransaction(UUID userId) {
    OffsetDateTime now = OffsetDateTime.parse("2026-08-09T00:00:00Z");
    return new StoredTransaction(
        UUID.randomUUID(),
        userId,
        UUID.randomUUID(),
        null,
        null,
        ReadTransactionType.EXPENSE,
        new BigDecimal("1200"),
        Currency.JPY,
        LocalDate.of(2026, 8, 9),
        "Mercari",
        null,
        "posted",
        true,
        "mail-candidate:source:1",
        now,
        now,
        null);
  }
}
