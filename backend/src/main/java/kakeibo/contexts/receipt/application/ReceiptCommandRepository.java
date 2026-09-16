package kakeibo.contexts.receipt.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptCommand;

/** Port interface for persisting and loading {@link ReceiptCommand} idempotency records. */
public interface ReceiptCommandRepository {
  Optional<ReceiptCommand> findByOwnerIdAndIdempotencyKey(UUID ownerId, String idempotencyKey);

  ReceiptCommand save(ReceiptCommand command);
}
