package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptDraftRepository extends JpaRepository<ReceiptDraftEntity, UUID> {

  Optional<ReceiptDraftEntity> findByReceipt_Id(UUID receiptId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
            select d from ReceiptDraftEntity d
            join fetch d.receipt r
            join fetch r.user
            left join fetch d.category
            where d.id = :draftId and r.user.id = :userId
            """)
  Optional<ReceiptDraftEntity> findForUpdate(
      @Param("draftId") UUID draftId, @Param("userId") UUID userId);

  @Query(
      """
            select d from ReceiptDraftEntity d
            join fetch d.receipt r
            left join fetch d.category
            where r.id = :receiptId
            """)
  Optional<ReceiptDraftEntity> findByReceiptIdWithReceipt(@Param("receiptId") UUID receiptId);

  @Query(
      """
            select d from ReceiptDraftEntity d
            join fetch d.receipt r
            where (d.rawOcrTextRef is not null or d.rawAiOutputRef is not null)
              and r.updatedAt < :cutoff
            """)
  List<ReceiptDraftEntity> findWithRawPayloadsBefore(@Param("cutoff") OffsetDateTime cutoff);
}
