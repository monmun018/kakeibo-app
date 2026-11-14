package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;

/** Persists the receipt session aggregate across upload, processing, review, and confirmation. */
public interface ReceiptSessionRepository {
    /** Persists a receipt session and returns its stored state. */
    ReceiptSession save(ReceiptSession session);

    /** Persists multiple sessions participating in one maintenance operation. */
    List<ReceiptSession> saveAll(List<ReceiptSession> sessions);

    /** Finds a receipt without applying an ownership predicate. */
    Optional<ReceiptSession> findById(UUID receiptId);

    /** Finds a receipt only when it belongs to the supplied user. */
    Optional<ReceiptSession> findOwned(UUID receiptId, UUID userId);

    /** Locks an owned receipt so concurrent commands cannot interleave transitions. */
    Optional<ReceiptSession> findOwnedForUpdate(UUID receiptId, UUID userId);

    /** Returns a stable page ordered by Receipt chronology. */
    List<ReceiptSession> findPage(
            UUID userId, String status, OffsetDateTime cursorCreatedAt, UUID cursorId, int limit);

    /** Finds upload sessions that have remained incomplete beyond their deadline. */
    List<ReceiptSession> findExpiredAwaitingUpload(OffsetDateTime now);
}
