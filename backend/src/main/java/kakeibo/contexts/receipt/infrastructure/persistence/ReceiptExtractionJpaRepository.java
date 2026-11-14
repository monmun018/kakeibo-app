package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptExtractionJpaRepository
        extends JpaRepository<ReceiptExtractionEntity, UUID> {
    Optional<ReceiptExtractionEntity> findByRunId(UUID runId);

    Optional<ReceiptExtractionEntity> findByReceiptId(UUID receiptId);
}
