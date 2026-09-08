package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptPosting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptPostingJpaRepository extends JpaRepository<ReceiptPosting, UUID> {
  Optional<ReceiptPosting> findByTransactionId(UUID transactionId);
}
