package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptDraftItemJpaRepository extends JpaRepository<ReceiptDraftItemEntity, UUID> {
    List<ReceiptDraftItemEntity> findByDraftIdOrderByOrdinalAsc(UUID draftId);

    @Modifying
    @Query("DELETE FROM ReceiptDraftItemEntity i WHERE i.draftId = :draftId")
    void deleteByDraftId(@Param("draftId") UUID draftId);
}
