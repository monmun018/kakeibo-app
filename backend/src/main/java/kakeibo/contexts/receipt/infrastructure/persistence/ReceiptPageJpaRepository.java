package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptPageJpaRepository extends JpaRepository<ReceiptPageEntity, UUID> {
    List<ReceiptPageEntity> findByReceiptIdOrderByReceiptPageOrdinalAsc(UUID receiptId);

    List<ReceiptPageEntity> findByAssetIdOrderByPageNumberAsc(UUID assetId);
}
