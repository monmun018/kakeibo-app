package kakeibo.contexts.receipt.application.port;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmRequest;

public interface ReceiptConfirmationStore {
  Optional<ReceiptConfirmRequest> findOwnedByIdempotencyKey(UUID userId, String idempotencyKey);

  Optional<ReceiptConfirmRequest> findForUpdate(UUID userId, String idempotencyKey);

  ReceiptConfirmRequest save(ReceiptConfirmRequest request);
}
