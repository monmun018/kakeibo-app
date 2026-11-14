package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptEvent;

/** Port interface for persisting and loading {@link ReceiptEvent} outbox stream records. */
public interface ReceiptEventRepository {
    List<ReceiptEvent> findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(
            UUID ownerId, Long afterSequence);

    List<ReceiptEvent> findUnpublishedEvents();

    ReceiptEvent save(ReceiptEvent event);

    Optional<ReceiptEvent> findById(UUID id);
}
