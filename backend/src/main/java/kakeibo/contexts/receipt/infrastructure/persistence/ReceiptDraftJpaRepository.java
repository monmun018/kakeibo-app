package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for {@link ReceiptDraftEntity}. */
public interface ReceiptDraftJpaRepository extends JpaRepository<ReceiptDraftEntity, UUID> {

    Optional<ReceiptDraftEntity> findByReceiptId(UUID receiptId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM ReceiptDraftEntity d WHERE d.receiptId = :receiptId")
    Optional<ReceiptDraftEntity> findByReceiptIdForUpdate(@Param("receiptId") UUID receiptId);
}
