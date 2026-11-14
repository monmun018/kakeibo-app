package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptPostingJpaRepository extends JpaRepository<ReceiptPostingEntity, UUID> {
    Optional<ReceiptPostingEntity> findByTransactionId(UUID transactionId);
}
