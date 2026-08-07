package kakeibo.contexts.ledger.transaction.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.port.TransactionReadPort;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ListTransactionsQueryHandlerTest {

  @Mock private TransactionReadPort transactionReadPort;
  @InjectMocks private ListTransactionsQueryHandler handler;

  @Test
  void forwardsFiltersAsOneQueryObject() {
    UUID userId = UUID.randomUUID();
    UUID accountId = UUID.randomUUID();
    UUID categoryId = UUID.randomUUID();
    LocalDate from = LocalDate.of(2026, 7, 1);
    LocalDate to = LocalDate.of(2026, 7, 31);
    ListTransactionsQuery query =
        new ListTransactionsQuery(
            userId, from, to, accountId, categoryId, ReadTransactionType.EXPENSE, 0, 20);
    when(transactionReadPort.search(userId, from, to, accountId, categoryId, "expense", 0, 20))
        .thenReturn(new TransactionReadPort.ReadPage(List.of(), 0, 20, 0));

    PageResult<TransactionReadItem> result = handler.handle(query);

    assertThat(result.items()).isEmpty();
    verify(transactionReadPort).search(userId, from, to, accountId, categoryId, "expense", 0, 20);
  }
}
