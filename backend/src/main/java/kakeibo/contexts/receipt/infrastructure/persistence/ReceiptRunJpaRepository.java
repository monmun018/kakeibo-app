package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptRunState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptRunJpaRepository extends JpaRepository<ReceiptRunEntity, UUID> {
    List<ReceiptRunEntity> findByReceiptIdOrderByAttemptDesc(UUID receiptId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ReceiptRunEntity r WHERE r.id = :id")
    Optional<ReceiptRunEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query(
            "SELECT r FROM ReceiptRunEntity r WHERE r.state = :state AND (r.leaseExpiresAt IS NULL OR r.leaseExpiresAt < :now)")
    List<ReceiptRunEntity> findExpiredLeases(
            @Param("state") ReceiptRunState state, @Param("now") OffsetDateTime now);
}
