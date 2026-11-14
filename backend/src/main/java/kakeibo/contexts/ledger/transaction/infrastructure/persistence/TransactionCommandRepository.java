package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data JPA repository for looking up and persisting idempotent transaction command records. */
public interface TransactionCommandRepository
        extends JpaRepository<TransactionCommandEntity, UUID> {

    Optional<TransactionCommandEntity> findByUserIdAndCommandKey(UUID userId, String commandKey);
}
