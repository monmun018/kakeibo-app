package kakeibo.contexts.receipt.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port interface for persisting and loading {@link ReceiptPage} records. */
public interface ReceiptPageRepository {
    Optional<ReceiptPage> findById(UUID id);

    List<ReceiptPage> findByReceiptIdOrderByReceiptPageOrdinalAsc(UUID receiptId);

    List<ReceiptPage> findByAssetIdOrderByPageNumberAsc(UUID assetId);

    ReceiptPage save(ReceiptPage page);

    List<ReceiptPage> saveAll(List<ReceiptPage> pages);
}
