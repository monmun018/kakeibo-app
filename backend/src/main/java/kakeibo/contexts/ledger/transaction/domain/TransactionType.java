package kakeibo.contexts.ledger.transaction.domain;

/** Identifies the canonical business direction and shape of a Ledger transaction. */
public enum TransactionType {
  OPENING_BALANCE,
  INCOME,
  EXPENSE,
  TRANSFER,
  ADJUSTMENT,
  LOAN_DRAWDOWN,
  LOAN_LENDING,
  LOAN_REPAYMENT,
  LOAN_COLLECTION;

  /** Parses a case-insensitive canonical type, returning {@code null} for missing legacy values. */
  public static TransactionType fromString(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      return TransactionType.valueOf(raw.trim().toUpperCase());
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  /** Indicates whether the transaction affects only its primary account. */
  public boolean isSingleWallet() {
    return this != TRANSFER;
  }
}
