package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptUploadIntent;

/** Port interface for persisting and loading {@link ReceiptUploadIntent} records. */
public interface ReceiptUploadIntentRepository {
    Optional<ReceiptUploadIntent> findById(UUID id);

    List<ReceiptUploadIntent> findByReceiptIdOrderByOrdinalAsc(UUID receiptId);

    Optional<ReceiptUploadIntent> findByReceiptIdAndOrdinal(UUID receiptId, Integer ordinal);

    ReceiptUploadIntent save(ReceiptUploadIntent intent);

    List<ReceiptUploadIntent> saveAll(List<ReceiptUploadIntent> intents);
}
