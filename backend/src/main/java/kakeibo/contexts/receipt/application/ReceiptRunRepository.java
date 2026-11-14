package kakeibo.contexts.receipt.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptRunState;

/** Port interface for persisting and loading {@link ReceiptRun} execution state. */
public interface ReceiptRunRepository {
    Optional<ReceiptRun> findById(UUID id);

    Optional<ReceiptRun> findByIdForUpdate(UUID id);

    List<ReceiptRun> findByReceiptIdOrderByAttemptDesc(UUID receiptId);

    List<ReceiptRun> findExpiredLeases(ReceiptRunState state, OffsetDateTime now);

    ReceiptRun save(ReceiptRun run);
}
