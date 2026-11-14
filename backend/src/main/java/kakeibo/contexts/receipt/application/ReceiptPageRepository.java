package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptPage;

/** Port interface for persisting and loading {@link ReceiptPage} records. */
public interface ReceiptPageRepository {
    Optional<ReceiptPage> findById(UUID id);

    List<ReceiptPage> findByReceiptIdOrderByReceiptPageOrdinalAsc(UUID receiptId);

    List<ReceiptPage> findByAssetIdOrderByPageNumberAsc(UUID assetId);

    ReceiptPage save(ReceiptPage page);

    List<ReceiptPage> saveAll(List<ReceiptPage> pages);
}
