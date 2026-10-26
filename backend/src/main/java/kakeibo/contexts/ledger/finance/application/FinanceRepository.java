package kakeibo.contexts.ledger.finance.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.finance.domain.FinanceBook;

/**
 * Persistence boundary for versioned financial books, operation receipts and owned ledger facts.
 */
public interface FinanceRepository {
  /** Loads a book, optionally serializing finance commands for its owner. */
  BookState load(UUID user, boolean lock);

  /** Stores one revision while the owning book is locked. */
  void save(UUID user, long version, FinanceBook book);

  /** Returns active owned ledger facts in stable identity order. */
  List<Fact> facts(UUID user);

  /** Returns a prior accepted request for safe replay. */
  Optional<Receipt> receipt(UUID user, String key);

  /** Returns an owned operation by identity. */
  Optional<Receipt> operation(UUID user, UUID id);

  /** Persists an operation and immutable request hash/result. */
  void receipt(UUID user, Receipt receipt);

  /** Links ledger rows so generic transaction/account deletion cannot orphan finance history. */
  void link(UUID user, UUID operation, UUID transaction);

  /** Releases active ownership after conversion undo while retaining immutable audit receipts. */
  void unlink(UUID user, UUID transaction);

  /** Returns owner-scoped operation receipts in chronological order for recovery UI. */
  List<Receipt> operations(UUID user);

  /** Indicates whether a transaction is owned by a finance operation. */
  boolean linked(UUID user, UUID transaction);

  /** Flushes ledger writes before dependent JDBC facts or FK links are read/written. */
  void flush();

  /** Optimistic version and the financial aggregate it protects. */
  record BookState(long version, FinanceBook book) {}

  /** Minimal facts needed to reconcile, fingerprint or restore a ledger entry. */
  record Fact(
      UUID id,
      UUID accountId,
      UUID toAccountId,
      UUID categoryId,
      String type,
      BigDecimal amount,
      String currency,
      LocalDate date,
      String note,
      String counterparty,
      String postingStatus,
      String originKind,
      OffsetDateTime createdAt,
      OffsetDateTime updatedAt,
      long version,
      String idempotencyKey,
      boolean sourceLocked) {}

  /** Durable command outcome and the before-image needed for explicitly reversing a conversion. */
  record Receipt(
      UUID id,
      String key,
      String hash,
      String action,
      UUID targetId,
      long version,
      List<UUID> transactionIds,
      Fact before,
      OffsetDateTime createdAt) {}
}
