package kakeibo.contexts.ledger.transaction.application;

/** Records durable Ledger integration events emitted by transaction workflows. */
public interface TransactionEvents {

  /** Appends the existing versioned transaction-deletion integration event. */
  void append(TransactionDeletedV1 event);
}
