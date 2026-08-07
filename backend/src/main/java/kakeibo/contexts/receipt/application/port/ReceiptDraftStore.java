package kakeibo.contexts.receipt.application.port;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftCorrection;

/** Owns persistence capabilities for editable receipt drafts and their correction history. */
public interface ReceiptDraftStore {
  /** Persists a draft while preserving its optimistic version contract. */
  ReceiptDraft save(ReceiptDraft draft);

  /** Persists and flushes a draft so version conflicts surface inside the current use case. */
  ReceiptDraft saveAndFlush(ReceiptDraft draft);

  /** Persists a collection of drafts and returns their stored state. */
  List<ReceiptDraft> saveAll(List<ReceiptDraft> drafts);

  /** Finds the draft belonging to a receipt, if processing has produced one. */
  Optional<ReceiptDraft> findByReceiptId(UUID receiptId);

  /** Locks an owned draft for a confirmation flow that must serialize concurrent writers. */
  Optional<ReceiptDraft> findForUpdate(UUID draftId, UUID userId);

  /** Finds drafts whose retained raw OCR or parser payload is older than the cutoff. */
  List<ReceiptDraft> findWithRawPayloadsBefore(OffsetDateTime cutoff);

  /** Appends an auditable description of user changes between two draft versions. */
  ReceiptDraftCorrection saveCorrection(ReceiptDraftCorrection correction);

  /**
   * Transitions corrections for one draft only when they currently have the expected source status.
   *
   * @return the number of correction rows transitioned
   */
  int updateCorrectionStatus(
      UUID draftId, String sourceStatus, String targetStatus, OffsetDateTime confirmedAt);
}
