package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftItem;

/** Port interface for persisting and loading {@link ReceiptDraftItem} records. */
public interface ReceiptDraftItemRepository {
    /** Finds a draft line item by identifier, or returns {@link Optional#empty()} if absent. */
    Optional<ReceiptDraftItem> findById(UUID id);

    /** Returns all line items belonging to {@code draftId} sorted by ascending {@code ordinal}. */
    List<ReceiptDraftItem> findByDraftIdOrderByOrdinalAsc(UUID draftId);

    /** Persists a single draft line item and returns the saved state. */
    ReceiptDraftItem save(ReceiptDraftItem item);

    /** Persists a batch of draft line items and returns the saved entities. */
    List<ReceiptDraftItem> saveAll(List<ReceiptDraftItem> items);

    /** Deletes all line items scoped to the specified {@code draftId}. */
    void deleteByDraftId(UUID draftId);

    /** Deletes the supplied collection of draft line items. */
    void deleteAll(List<ReceiptDraftItem> items);
}
