package kakeibo.contexts.ledger.account.application;

import java.util.UUID;

/** Supplies transaction-usage checks required by account mutation rules. */
public interface AccountUsage {
  /** Reports whether active Ledger transactions still reference an account. */
  boolean hasTransactions(UUID userId, UUID accountId);

  /** Permanently removes soft-deleted transactions before account deletion is evaluated. */
  long purgeSoftDeletedTransactions(UUID userId, UUID accountId);
}
