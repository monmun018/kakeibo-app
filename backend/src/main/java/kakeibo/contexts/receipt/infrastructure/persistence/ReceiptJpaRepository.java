package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptState;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data JPA repository for the {@link ReceiptEntity} root aggregate. */
public interface ReceiptJpaRepository extends JpaRepository<ReceiptEntity, UUID> {

    Optional<ReceiptEntity> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ReceiptEntity r WHERE r.id = :id AND r.ownerId = :ownerId")
    Optional<ReceiptEntity> findByIdAndOwnerIdForUpdate(
            @Param("id") UUID id, @Param("ownerId") UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ReceiptEntity r WHERE r.id = :id")
    Optional<ReceiptEntity> findByIdForUpdate(@Param("id") UUID id);

    List<ReceiptEntity> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId, Pageable pageable);

    List<ReceiptEntity> findByOwnerIdAndStateOrderByCreatedAtDesc(
            UUID ownerId, ReceiptState state, Pageable pageable);

    @Query(
            value =
                    """
                        SELECT * FROM receipts
                        WHERE owner_id = :ownerId
                            AND ((:state IS NULL AND state <> 'CANCELLED') OR state = :state)
                            AND (
                                    CAST(:cursorCreatedAt AS TIMESTAMPTZ) IS NULL
                                    OR created_at < :cursorCreatedAt
                                    OR (created_at = :cursorCreatedAt AND id < :cursorId)
                            )
                        ORDER BY created_at DESC, id DESC
                        LIMIT :limit
                        """,
            nativeQuery = true)
    List<ReceiptEntity> findListPage(
            @Param("ownerId") UUID ownerId,
            @Param("state") String state,
            @Param("cursorCreatedAt") java.time.OffsetDateTime cursorCreatedAt,
            @Param("cursorId") UUID cursorId,
            @Param("limit") int limit);

    @Query(
            value = "SELECT state, count(*) FROM receipts WHERE owner_id = :ownerId GROUP BY state",
            nativeQuery = true)
    List<Object[]> countByStateForOwner(@Param("ownerId") UUID ownerId);
}
