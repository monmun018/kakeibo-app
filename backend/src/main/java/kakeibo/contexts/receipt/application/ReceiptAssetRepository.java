package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;

/** Port interface for persisting and loading {@link ReceiptAsset} records. */
public interface ReceiptAssetRepository {
    /** Finds a receipt asset by its identifier, or returns {@link Optional#empty()} if absent. */
    Optional<ReceiptAsset> findById(UUID id);

    /** Returns all assets belonging to {@code receiptId} sorted by ascending {@code ordinal}. */
    List<ReceiptAsset> findByReceiptIdOrderByOrdinalAsc(UUID receiptId);

    /** Persists a single receipt asset and returns the saved state. */
    ReceiptAsset save(ReceiptAsset asset);

    /** Persists a batch of receipt assets and returns the saved entities. */
    List<ReceiptAsset> saveAll(List<ReceiptAsset> assets);
}
