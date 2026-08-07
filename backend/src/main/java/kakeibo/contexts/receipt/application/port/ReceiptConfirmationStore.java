package kakeibo.contexts.receipt.application.port;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmRequest;

/** Persists idempotent receipt-confirmation attempts behind the application boundary. */
public interface ReceiptConfirmationStore {
  /** Finds an existing confirmation owned by a user for replaying an idempotent request. */
  Optional<ReceiptConfirmRequest> findOwnedByIdempotencyKey(UUID userId, String idempotencyKey);

  /** Locks an idempotency slot so concurrent confirmations cannot create duplicate transactions. */
  Optional<ReceiptConfirmRequest> findForUpdate(UUID userId, String idempotencyKey);

  /** Persists the current confirmation outcome and returns the stored state. */
  ReceiptConfirmRequest save(ReceiptConfirmRequest request);
}
