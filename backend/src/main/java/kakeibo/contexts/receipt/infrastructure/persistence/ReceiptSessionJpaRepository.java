package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptSessionJpaRepository extends JpaRepository<ReceiptSessionEntity, UUID> {

    Optional<ReceiptSessionEntity> findByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
                        select r from ReceiptSessionEntity r
                        where r.id = :receiptId and r.userId = :userId
                        """)
    Optional<ReceiptSessionEntity> findForUpdate(
            @Param("receiptId") UUID receiptId, @Param("userId") UUID userId);

    @Query(
            value =
                    """
                        select * from receipt_sessions
                        where user_id = :userId
                            and (:status is null or receipt_status = :status)
                            and not (
                                    receipt_status = 'AWAITING_UPLOAD'
                                    and awaiting_upload_expires_at is not null
                                    and awaiting_upload_expires_at <= now()
                            )
                            and (
                                    cast(:cursorCreatedAt as timestamptz) is null
                                    or created_at < :cursorCreatedAt
                                    or (created_at = :cursorCreatedAt and id < :cursorId)
                            )
                        order by created_at desc, id desc
                        limit :limit
                        """,
            nativeQuery = true)
    List<ReceiptSessionEntity> findListPage(
            @Param("userId") UUID userId,
            @Param("status") String status,
            @Param("cursorCreatedAt") OffsetDateTime cursorCreatedAt,
            @Param("cursorId") UUID cursorId,
            @Param("limit") int limit);

    @Query(
            """
                        select r from ReceiptSessionEntity r
                        where r.receiptStatus = 'AWAITING_UPLOAD'
                            and r.awaitingUploadExpiresAt is not null
                            and r.awaitingUploadExpiresAt < :now
                        """)
    List<ReceiptSessionEntity> findExpiredAwaitingUpload(@Param("now") OffsetDateTime now);
}
