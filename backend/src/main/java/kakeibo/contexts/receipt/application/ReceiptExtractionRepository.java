package kakeibo.contexts.receipt.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptExtraction;

/** Port interface for persisting and loading {@link ReceiptExtraction} machine outputs. */
public interface ReceiptExtractionRepository {
    Optional<ReceiptExtraction> findByRunId(UUID runId);

    Optional<ReceiptExtraction> findByReceiptId(UUID receiptId);

    ReceiptExtraction save(ReceiptExtraction extraction);
}
