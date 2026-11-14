package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptEvidenceJpaRepository extends JpaRepository<ReceiptEvidenceEntity, UUID> {
    List<ReceiptEvidenceEntity> findByExtractionId(UUID extractionId);

    List<ReceiptEvidenceEntity> findByReceiptId(UUID receiptId);

    List<ReceiptEvidenceEntity> findByReceiptIdAndFieldPath(UUID receiptId, String fieldPath);
}
