package kakeibo.contexts.receipt.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftRevision;

/** Port interface for persisting and loading {@link ReceiptDraftRevision} records. */
public interface ReceiptDraftRevisionRepository {
    List<ReceiptDraftRevision> findByDraftIdOrderByVersionDesc(UUID draftId);

    Optional<ReceiptDraftRevision> findByDraftIdAndVersion(UUID draftId, Long version);

    ReceiptDraftRevision save(ReceiptDraftRevision revision);
}
