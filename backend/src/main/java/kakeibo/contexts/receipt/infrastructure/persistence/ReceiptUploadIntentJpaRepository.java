package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptUploadIntentJpaRepository
        extends JpaRepository<ReceiptUploadIntentEntity, UUID> {
    List<ReceiptUploadIntentEntity> findByReceiptIdOrderByOrdinalAsc(UUID receiptId);

    Optional<ReceiptUploadIntentEntity> findByReceiptIdAndOrdinal(UUID receiptId, Integer ordinal);
}
