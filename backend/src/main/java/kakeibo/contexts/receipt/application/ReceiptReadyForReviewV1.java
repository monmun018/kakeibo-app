package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Domain fact emitted when an OCR-processed receipt session transitions to the reviewable ready
 * state.
 *
 * @param eventId unique time-ordered identifier assigned to this outbox domain event
 * @param userId owner of the receipt session
 * @param receiptId unique identifier of the receipt session ready for user review
 * @param occurredAt timestamp when the review draft was finalized and persisted
 */
public record ReceiptReadyForReviewV1(
        UUID eventId, UUID userId, UUID receiptId, OffsetDateTime occurredAt) {

    /** Enforces non-null invariants for durable domain event serialization. */
    public ReceiptReadyForReviewV1 {
        if (eventId == null) {
            throw new IllegalArgumentException("eventId is required");
        }
        if (userId == null) {
            throw new IllegalArgumentException("userId is required");
        }
        if (receiptId == null) {
            throw new IllegalArgumentException("receiptId is required");
        }
        if (occurredAt == null) {
            throw new IllegalArgumentException("occurredAt is required");
        }
    }
}
