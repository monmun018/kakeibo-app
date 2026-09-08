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

  Receipt save(Receipt receipt);

  void flush();
}
