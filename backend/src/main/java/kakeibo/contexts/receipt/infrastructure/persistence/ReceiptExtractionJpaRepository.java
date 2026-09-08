package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptExtraction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptExtractionJpaRepository extends JpaRepository<ReceiptExtraction, UUID> {
  Optional<ReceiptExtraction> findByRunId(UUID runId);

  Optional<ReceiptExtraction> findByReceiptId(UUID receiptId);
}
