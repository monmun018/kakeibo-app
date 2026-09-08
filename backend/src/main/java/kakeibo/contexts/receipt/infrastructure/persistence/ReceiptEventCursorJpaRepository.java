package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptEventCursor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptEventCursorJpaRepository extends JpaRepository<ReceiptEventCursor, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT c FROM ReceiptEventCursor c WHERE c.ownerId = :ownerId")
  Optional<ReceiptEventCursor> findByOwnerIdForUpdate(@Param("ownerId") UUID ownerId);
}
