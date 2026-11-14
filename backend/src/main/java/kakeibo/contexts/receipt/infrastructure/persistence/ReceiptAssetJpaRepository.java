package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptAssetJpaRepository extends JpaRepository<ReceiptAssetEntity, UUID> {
    List<ReceiptAssetEntity> findByReceiptIdOrderByOrdinalAsc(UUID receiptId);
}
