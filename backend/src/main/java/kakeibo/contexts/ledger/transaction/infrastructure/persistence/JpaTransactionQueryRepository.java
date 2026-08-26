package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/** Implements direct transaction projections without reconstructing write aggregates. */
@Component
public final class JpaTransactionQueryRepository implements TransactionQueryRepository {

  private final TransactionJpaRepository transactions;

  /** Creates the projection repository over transaction JPA rows. */
  public JpaTransactionQueryRepository(TransactionJpaRepository transactions) {
    this.transactions = transactions;
  }

  @Override
  public BigDecimal currentNetEffect(UUID accountId) {
    BigDecimal effect = transactions.sumNetEffectByAccountId(accountId);
    return effect != null ? effect : BigDecimal.ZERO;
  }

  @Override
  public ReadPage search(
      UUID userId,
      LocalDate fromDate,
      LocalDate toDate,
      UUID accountId,
      UUID categoryId,
      TransactionType type,
      String query,
      int page,
      int size) {
    var resultPage =
        transactions.searchByUserWithFilters(
            userId,
            fromDate,
            toDate,
            accountId,
            categoryId,
            type == null ? null : TransactionTypeMapper.toStorage(type),
            query,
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
      TransactionType type) {
    return transactions
        .findVisibleByFilters(
            userId,
            fromDate,
            toDate,
            accountId,
            categoryId,
            type == null ? null : TransactionTypeMapper.toStorage(type))
        .stream()
        .map(this::toRow)
        .toList();
  }

  @Override
  public Map<UUID, BigDecimal> expenseTotalsByCategory(
      UUID userId, LocalDate fromDate, LocalDate toDate) {
    return transactions
        .findVisibleByFilters(userId, fromDate, toDate, null, null, "expense")
        .stream()
        .filter(transaction -> transaction.getCategory() != null)
        .collect(
            Collectors.groupingBy(
                transaction -> transaction.getCategory().getId(),
                Collectors.mapping(
                    TransactionEntity::getAmount,
                    Collectors.reducing(BigDecimal.ZERO, BigDecimal::add))));
  }

  /** Maps a transaction row directly to the application projection vocabulary. */
  private ReadTransactionRow toRow(TransactionEntity entity) {
    return new ReadTransactionRow(
        entity.getId(),
        entity.getUserId(),
        entity.getAccount().getId(),
        entity.getToAccount() != null ? entity.getToAccount().getId() : null,
        entity.getCategory() != null ? entity.getCategory().getId() : null,
        TransactionTypeMapper.toDomain(entity.getType()),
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
