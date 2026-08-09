package kakeibo.contexts.ledger.transaction.application.port;

import kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1;

/** Inward Ledger boundary for atomically recording transaction-deletion events. */
public interface TransactionDeletionOutboxPort {
  /** Appends a versioned deletion event to the transaction's durable outbox. */
  void append(TransactionDeletedV1 event);
}
