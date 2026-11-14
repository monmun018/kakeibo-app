package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftCorrection;

/** Persists Receipt draft correction history independently from the editable draft model. */
public interface ReceiptDraftCorrectionRepository {

    /** Appends an auditable description of user changes between draft versions. */
    ReceiptDraftCorrection save(ReceiptDraftCorrection correction);

    /** Transitions correction rows from one lifecycle status to another. */
    int updateCorrectionStatus(
            UUID draftId, String sourceStatus, String targetStatus, OffsetDateTime confirmedAt);
}
