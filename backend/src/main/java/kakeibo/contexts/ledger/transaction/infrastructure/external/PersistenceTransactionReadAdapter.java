package kakeibo.contexts.ledger.transaction.infrastructure.external;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.port.TransactionReadPort;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionRepository;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
public class PersistenceTransactionReadAdapter implements TransactionReadPort {

  private final TransactionRepository transactionRepository;

  public PersistenceTransactionReadAdapter(TransactionRepository transactionRepository) {
    this.transactionRepository = transactionRepository;
  }

  @Override
  public BigDecimal currentNetEffect(UUID accountId) {
    BigDecimal effect = transactionRepository.sumNetEffectByAccountId(accountId);
    return effect != null ? effect : BigDecimal.ZERO;
  }

  @Override
  public boolean hasIdempotencyKey(UUID userId, String idempotencyKey) {
    return transactionRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey).isPresent();
  }

  @Override
  public boolean existsDuplicate(
      UUID userId, UUID accountId, LocalDate txnDate, BigDecimal amount, String note) {
    return transactionRepository.existsDuplicate(userId, accountId, txnDate, amount, note);
  }

  @Override
  public ReadPage search(
      UUID userId,
      LocalDate fromDate,
      LocalDate toDate,
      UUID accountId,
      UUID categoryId,
      String type,
      int page,
      int size) {
    var resultPage =
        transactionRepository.searchByUserWithFilters(
            userId,
            fromDate,
            toDate,
            accountId,
            categoryId,
            type,
            PageRequest.of(
                Math.max(page, 0),
                Math.max(size, 1),
                Sort.by(Sort.Direction.DESC, "txnDate")
                    .and(Sort.by(Sort.Direction.DESC, "createdAt"))));
    return new ReadPage(
        resultPage.getContent().stream().map(this::toRow).toList(),
        resultPage.getNumber(),
        resultPage.getSize(),
        resultPage.getTotalElements());
  }

  @Override
  public List<ReadTransactionRow> findForCalendar(
      UUID userId,
      LocalDate fromDate,
      LocalDate toDate,
      UUID accountId,
      UUID categoryId,
      String type) {
    return transactionRepository
        .findVisibleByFilters(userId, fromDate, toDate, accountId, categoryId, type)
        .stream()
        .map(this::toRow)
        .toList();
  }

  private ReadTransactionRow toRow(TransactionEntity entity) {
    return new ReadTransactionRow(
        entity.getId(),
        entity.getUserId(),
        entity.getAccount().getId(),
        entity.getToAccount() != null ? entity.getToAccount().getId() : null,
        entity.getCategory() != null ? entity.getCategory().getId() : null,
        entity.getType(),
        entity.getAmount(),
        Currency.of(entity.getCurrency()),
        entity.getTxnDate(),
        entity.getCounterpartyName(),
        entity.getNote(),
        entity.getPostingStatus(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }
}
