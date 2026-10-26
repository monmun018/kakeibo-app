package kakeibo.contexts.ledger.finance.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.ledger.finance.domain.FinanceBook;

/**
 * Transfers obligation/audit state together with the owning Ledger backup, never as a second
 * ledger.
 */
public interface FinancialBackupPort {
  /** Snapshots the owner's finance state and active transaction links. */
  Archive export(UUID user);

  /** Removes finance references before a clean Ledger restore. */
  void clear(UUID user);

  /** Rejects an unsafe merge before any core records are changed. */
  void validateMerge(UUID user, Archive archive);

  /**
   * Restores validated state after account, category and active transaction identities are mapped.
   */
  void restore(
      UUID user,
      Archive archive,
      Map<UUID, UUID> accounts,
      Map<UUID, UUID> transactions,
      Map<UUID, UUID> categories);

  /** Complete non-wallet finance snapshot with operation receipts and protected links. */
  record Archive(FinanceBook book, List<FinanceRepository.Receipt> operations, List<Link> links) {
    public Archive {
      book = book == null ? FinanceBook.empty() : book;
      operations = List.copyOf(operations == null ? List.of() : operations);
      links = List.copyOf(links == null ? List.of() : links);
    }

    /** Produces defaults for pre-finance backup versions. */
    public static Archive empty() {
      return new Archive(FinanceBook.empty(), List.of(), List.of());
    }

    /** Detects whether a restore actually carries financial identities. */
    public boolean present() {
      return !book.loans().isEmpty()
          || !book.cards().isEmpty()
          || !book.reconciliations().isEmpty()
          || !operations.isEmpty()
          || !links.isEmpty()
          || !book.reversedOperations().isEmpty();
    }
  }

  /** Active ledger-to-operation reference validated during restore. */
  record Link(UUID transactionId, UUID operationId) {}
}
