package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptConfirmRequestJpaRepository
        extends JpaRepository<ReceiptConfirmRequestEntity, UUID> {

    Optional<ReceiptConfirmRequestEntity> findByUserIdAndIdempotencyKey(
            UUID userId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
                        select r from ReceiptConfirmRequestEntity r
                        where r.userId = :userId and r.idempotencyKey = :idempotencyKey
                        """)
    Optional<ReceiptConfirmRequestEntity> findForUpdate(
            @Param("userId") UUID userId, @Param("idempotencyKey") String idempotencyKey);
}
