package kakeibo.contexts.receipt.domain;

import java.util.Optional;
import java.util.UUID;

/** Port interface for persisting and loading {@link ReceiptExtraction} machine outputs. */
public interface ReceiptExtractionRepository {
    Optional<ReceiptExtraction> findByRunId(UUID runId);

    Optional<ReceiptExtraction> findByReceiptId(UUID receiptId);

    ReceiptExtraction save(ReceiptExtraction extraction);
}
