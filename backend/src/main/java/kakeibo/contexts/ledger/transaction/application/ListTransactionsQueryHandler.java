package kakeibo.contexts.ledger.transaction.application;

import java.time.LocalDate;
import java.util.List;
import kakeibo.contexts.ledger.transaction.application.port.TransactionReadPort;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ListTransactionsQueryHandler {

  private final TransactionReadPort transactionReadPort;

  public ListTransactionsQueryHandler(TransactionReadPort transactionReadPort) {
    this.transactionReadPort = transactionReadPort;
  }

  @Transactional(readOnly = true)
  public PageResult<TransactionReadItem> handle(ListTransactionsQuery query) {
    LocalDate fromDate = query.from() != null ? query.from() : LocalDate.of(1970, 1, 1);
    LocalDate toDate = query.to() != null ? query.to() : LocalDate.now().plusYears(100);
    TransactionReadPort.ReadPage resultPage =
        transactionReadPort.search(
            query.userId(),
            fromDate,
            toDate,
            query.accountId(),
            query.categoryId(),
            query.type() != null ? query.type().value() : null,
            query.page(),
            query.size());

    List<TransactionReadItem> items = resultPage.items().stream().map(this::toReadItem).toList();
    return new PageResult<>(items, resultPage.page(), resultPage.size(), resultPage.total());
  }

  private TransactionReadItem toReadItem(TransactionReadPort.ReadTransactionRow entity) {
    return new TransactionReadItem(
        entity.transactionId(),
        ReadTransactionType.of(entity.type()),
        entity.amount(),
        entity.currency(),
        entity.txnDate(),
        entity.accountId(),
        entity.toAccountId(),
        entity.categoryId(),
        entity.counterpartyName(),
        entity.note(),
        entity.postingStatus());
  }
}
