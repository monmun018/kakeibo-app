package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptUploadIntent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptUploadIntentJpaRepository extends JpaRepository<ReceiptUploadIntent, UUID> {
  List<ReceiptUploadIntent> findByReceiptIdOrderByOrdinalAsc(UUID receiptId);

  Optional<ReceiptUploadIntent> findByReceiptIdAndOrdinal(UUID receiptId, Integer ordinal);
}
