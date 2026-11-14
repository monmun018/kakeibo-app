package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;

/** Persists editable Receipt drafts. */
public interface ReceiptDraftRepository {
    Optional<ReceiptDraft> findById(UUID id);

    /** Persists a draft while preserving its optimistic version contract. */
    ReceiptDraft save(ReceiptDraft draft);

    /** Persists and flushes a draft so version conflicts surface in the current command. */
    ReceiptDraft saveAndFlush(ReceiptDraft draft);

    /** Persists multiple drafts participating in one maintenance operation. */
    List<ReceiptDraft> saveAll(List<ReceiptDraft> drafts);

    /** Finds the draft belonging to a receipt, if processing has produced one. */
    Optional<ReceiptDraft> findByReceiptId(UUID receiptId);

    /** Locks a draft by receipt id for serialized updates. */
    Optional<ReceiptDraft> findByReceiptIdForUpdate(UUID receiptId);

    /** Locks an owned draft for a serialized confirmation or update flow. */
    Optional<ReceiptDraft> findForUpdate(UUID draftId, UUID userId);

    /** Finds drafts whose retained raw payloads are older than the cutoff. */
    List<ReceiptDraft> findWithRawPayloadsBefore(OffsetDateTime cutoff);
}
