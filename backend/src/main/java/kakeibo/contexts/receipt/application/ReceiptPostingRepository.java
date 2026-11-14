package kakeibo.contexts.receipt.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptPosting;

/** Port interface for persisting and loading {@link ReceiptPosting} confirmation records. */
public interface ReceiptPostingRepository {
    Optional<ReceiptPosting> findByReceiptId(UUID receiptId);

    Optional<ReceiptPosting> findByTransactionId(UUID transactionId);

    ReceiptPosting save(ReceiptPosting posting);
}
