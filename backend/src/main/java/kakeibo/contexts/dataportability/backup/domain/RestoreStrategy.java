package kakeibo.contexts.dataportability.backup.domain;

/** Enumerates restore execution strategies when writing backup snapshot data into ledger tables. */
public enum RestoreStrategy {
  /**
   * Purges all existing user ledger data in FK order and recreates exact snapshot preserving UUIDs.
   */
  CLEAN_RESTORE,

  /**
   * Preserves existing records, deduplicating accounts/categories by name/code, and appending new
   * transactions/budgets.
   */
  MERGE
}
