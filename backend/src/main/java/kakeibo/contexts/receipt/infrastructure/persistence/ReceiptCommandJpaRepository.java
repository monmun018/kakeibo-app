package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptCommand;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptCommandJpaRepository extends JpaRepository<ReceiptCommand, UUID> {
  Optional<ReceiptCommand> findByOwnerIdAndIdempotencyKey(UUID ownerId, String idempotencyKey);
}
