package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptAssetJpaRepository extends JpaRepository<ReceiptAsset, UUID> {
  List<ReceiptAsset> findByReceiptIdOrderByOrdinalAsc(UUID receiptId);

  Optional<ReceiptAsset> findByReceiptIdAndOrdinal(UUID receiptId, Integer ordinal);
}
