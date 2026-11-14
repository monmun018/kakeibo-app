package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptEvent;

/** Port interface for persisting and loading {@link ReceiptEvent} outbox stream records. */
public interface ReceiptEventRepository {
    List<ReceiptEvent> findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(
            UUID ownerId, Long afterSequence);

    List<ReceiptEvent> findUnpublishedEvents();

    ReceiptEvent save(ReceiptEvent event);

    Optional<ReceiptEvent> findById(UUID id);

    /**
     * Atomically allocates the next strictly monotonic sequence number for the given owner.
     *
     * @param ownerId owner UUID
     * @return newly allocated sequence number
     */
    long allocateNextSequence(UUID ownerId);

    /**
     * Explicitly initializes or overrides the current sequence cursor for the given owner.
     *
     * @param ownerId owner UUID
     * @param sequence target sequence value
     */
    void upsertCursorSequence(UUID ownerId, long sequence);

    /**
     * Returns the last allocated sequence number from the cursor table for the given owner, if
     * present.
     */
    Optional<Long> findLastCursorSequence(UUID ownerId);

    /** Returns the highest persisted event sequence for the given owner, or {@code 0} if none. */
    long findMaxSequenceByOwnerId(UUID ownerId);

    /**
     * Returns persisted events for the given owner in the half-open sequence range {@code
     * (afterSequence, upToSequence]} ordered ascending by sequence.
     */
    List<ReceiptEvent> findByOwnerIdAndSequenceRange(
            UUID ownerId, long afterSequence, long upToSequence);
}
