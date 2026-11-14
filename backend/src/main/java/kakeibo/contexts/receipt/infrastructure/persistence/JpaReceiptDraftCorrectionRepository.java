package kakeibo.contexts.receipt.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Implements Receipt draft correction-history persistence with JPA. */
@Component
@RequiredArgsConstructor
public class JpaReceiptDraftCorrectionRepository
        implements ReceiptDraftCorrectionRepository {

    private final ReceiptDraftCorrectionJpaRepository corrections;
    private final ReceiptDraftJpaRepository drafts;
    private final ReceiptSessionJpaRepository sessions;
    private final ReceiptPersistenceMapper mapper;

    @Override
    public ReceiptDraftCorrection save(ReceiptDraftCorrection correction) {
        ReceiptDraftCorrectionEntity entity =
                correction.getId() == null
                        ? new ReceiptDraftCorrectionEntity()
                        : corrections.findById(correction.getId()).orElseGet(ReceiptDraftCorrectionEntity::new);
        ReceiptDraftEntity draft = drafts.getReferenceById(correction.getDraftId());
        ReceiptSessionEntity receipt = sessions.getReferenceById(correction.getReceiptId());
        return mapper.toModel(
                corrections.save(mapper.updateEntity(correction, entity, draft, receipt)));
    }

    @Override
    public int updateCorrectionStatus(
            UUID draftId, String sourceStatus, String targetStatus, OffsetDateTime confirmedAt) {
        return corrections.updateStatusForDraft(draftId, sourceStatus, targetStatus, confirmedAt);
    }
}
