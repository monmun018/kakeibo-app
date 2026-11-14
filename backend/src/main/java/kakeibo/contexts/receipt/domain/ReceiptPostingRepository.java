package kakeibo.contexts.receipt.domain;

import java.util.Optional;
import java.util.UUID;

/** Port interface for persisting and loading {@link ReceiptPosting} confirmation records. */
public interface ReceiptPostingRepository {
    Optional<ReceiptPosting> findByReceiptId(UUID receiptId);

    Optional<ReceiptPosting> findByTransactionId(UUID transactionId);

    ReceiptPosting save(ReceiptPosting posting);

    /**
     * Inserts a new irreversible posting record linking a confirmed receipt to its canonical ledger
     * transaction, throwing a data integrity violation if a posting already exists.
     */
    void insertPosting(
            UUID receiptId,
            UUID transactionId,
            long confirmedVersion,
            String confirmedSnapshotJson);
}
