package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptPage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptPageJpaRepository extends JpaRepository<ReceiptPage, UUID> {
  List<ReceiptPage> findByReceiptIdOrderByReceiptPageOrdinalAsc(UUID receiptId);

  List<ReceiptPage> findByAssetIdOrderByPageNumberAsc(UUID assetId);
}
