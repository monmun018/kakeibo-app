package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;

/** Port interface for persisting and loading {@link ReceiptAsset} records. */
public interface ReceiptAssetRepository {
  Optional<ReceiptAsset> findById(UUID id);

  List<ReceiptAsset> findByReceiptIdOrderByOrdinalAsc(UUID receiptId);

  ReceiptAsset save(ReceiptAsset asset);

  List<ReceiptAsset> saveAll(List<ReceiptAsset> assets);
}
