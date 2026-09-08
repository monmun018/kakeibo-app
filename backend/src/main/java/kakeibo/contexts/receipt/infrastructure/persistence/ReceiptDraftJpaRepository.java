package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for {@link ReceiptDraft}. */
public interface ReceiptDraftJpaRepository extends JpaRepository<ReceiptDraft, UUID> {

  Optional<ReceiptDraft> findByReceiptId(UUID receiptId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT d FROM ReceiptDraft d WHERE d.receiptId = :receiptId")
  Optional<ReceiptDraft> findByReceiptIdForUpdate(@Param("receiptId") UUID receiptId);
}
