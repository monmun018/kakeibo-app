package kakeibo.contexts.receipt.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.Receipt;

/** Port interface for persisting and loading {@link Receipt} root aggregates. */
public interface ReceiptRepository {
    Optional<Receipt> findById(UUID id);

    Optional<Receipt> findByIdAndOwnerId(UUID id, UUID ownerId);

    Optional<Receipt> findByIdAndOwnerIdForUpdate(UUID id, UUID ownerId);

    Optional<Receipt> findByIdForUpdate(UUID id);

    /**
     * Returns a chronological page of receipts owned by the user, optionally filtered by state.
     *
     * @param ownerId user id of the receipt owner
     * @param state optional lifecycle state filter
     * @param cursorCreatedAt created_at timestamp of the previous page tail cursor
     * @param cursorId id of the previous page tail cursor
     * @param limit maximum number of receipts to retrieve
     * @return list of receipts matching the criteria ordered by creation date descending
     */
    java.util.List<Receipt> findPage(
            UUID ownerId,
            kakeibo.contexts.receipt.domain.model.ReceiptState state,
            java.time.OffsetDateTime cursorCreatedAt,
            UUID cursorId,
            int limit);

    java.util.Map<kakeibo.contexts.receipt.domain.model.ReceiptState, Long> countByStateForOwner(
            UUID ownerId);

    Receipt save(Receipt receipt);

    void flush();
}
