package kakeibo.contexts.receipt.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptDraftCorrectionJpaRepository
        extends JpaRepository<ReceiptDraftCorrectionEntity, UUID> {

    @Modifying
    @Query(
            """
                        update ReceiptDraftCorrectionEntity correction
                             set correction.status = :targetStatus,
                                     correction.confirmedAt = :confirmedAt
                         where correction.draft.id = :draftId
                             and correction.status = :sourceStatus
                        """)
    int updateStatusForDraft(
            @Param("draftId") UUID draftId,
            @Param("sourceStatus") String sourceStatus,
            @Param("targetStatus") String targetStatus,
            @Param("confirmedAt") OffsetDateTime confirmedAt);
}
