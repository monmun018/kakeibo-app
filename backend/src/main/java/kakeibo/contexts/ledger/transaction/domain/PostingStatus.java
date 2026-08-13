package kakeibo.contexts.ledger.transaction.domain;

/** Identifies whether a transaction is finalized or still pending settlement. */
public enum PostingStatus {
  POSTED,
  PENDING
}
