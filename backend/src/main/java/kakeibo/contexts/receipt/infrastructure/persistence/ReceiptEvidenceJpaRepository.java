package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptEvidence;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptEvidenceJpaRepository extends JpaRepository<ReceiptEvidence, UUID> {
  List<ReceiptEvidence> findByExtractionId(UUID extractionId);

  List<ReceiptEvidence> findByReceiptId(UUID receiptId);

  List<ReceiptEvidence> findByReceiptIdAndFieldPath(UUID receiptId, String fieldPath);
}
