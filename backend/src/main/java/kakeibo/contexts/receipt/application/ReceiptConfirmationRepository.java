package kakeibo.contexts.receipt.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmRequest;

/** Persists idempotent Receipt confirmation attempts. */
public interface ReceiptConfirmationRepository {
    /** Finds an owned confirmation request for replaying an idempotent command. */
    Optional<ReceiptConfirmRequest> findOwnedByIdempotencyKey(UUID userId, String idempotencyKey);

    /** Locks an idempotency slot so concurrent confirmations cannot create duplicates. */
    Optional<ReceiptConfirmRequest> findForUpdate(UUID userId, String idempotencyKey);

    /** Persists the current confirmation outcome and returns its stored state. */
    ReceiptConfirmRequest save(ReceiptConfirmRequest request);
}
