package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftCorrection;

public interface ReceiptDraftStore {
  ReceiptDraft save(ReceiptDraft draft);

  ReceiptDraft saveAndFlush(ReceiptDraft draft);

  List<ReceiptDraft> saveAll(List<ReceiptDraft> drafts);

  Optional<ReceiptDraft> findByReceiptId(UUID receiptId);

  Optional<ReceiptDraft> findForUpdate(UUID draftId, UUID userId);

  List<ReceiptDraft> findWithRawPayloadsBefore(OffsetDateTime cutoff);

  ReceiptDraftCorrection saveCorrection(ReceiptDraftCorrection correction);

  int updateCorrectionStatus(
      UUID draftId, String sourceStatus, String targetStatus, OffsetDateTime confirmedAt);
}
