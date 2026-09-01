package kakeibo.contexts.ledger.transaction.domain;

import java.util.Optional;
import java.util.UUID;

/** Persists source provenance independently from the transaction aggregate row. */
public interface TransactionSourceRepository {

  /** Inserts or updates provenance for the supplied transaction identity. */
  TransactionSource upsert(UUID transactionId, TransactionSource source);

  /** Finds provenance associated with a transaction. */
  Optional<TransactionSource> find(UUID transactionId);

  /** Finds transaction identity by its deterministic source document reference. */
  Optional<UUID> findTransactionIdBySourceDocumentRef(String sourceDocumentRef);
}
