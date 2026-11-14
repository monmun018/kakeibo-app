package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptCommandJpaRepository extends JpaRepository<ReceiptCommandEntity, UUID> {
    Optional<ReceiptCommandEntity> findByOwnerIdAndIdempotencyKey(
            UUID ownerId, String idempotencyKey);
}
