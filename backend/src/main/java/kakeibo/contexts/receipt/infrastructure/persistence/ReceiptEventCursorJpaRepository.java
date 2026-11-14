package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptEventCursorJpaRepository
        extends JpaRepository<ReceiptEventCursorEntity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ReceiptEventCursorEntity c WHERE c.ownerId = :ownerId")
    Optional<ReceiptEventCursorEntity> findByOwnerIdForUpdate(@Param("ownerId") UUID ownerId);
}
