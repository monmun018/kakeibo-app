package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data JPA repository for persisted account safe-deletion operations. */
public interface AccountDeletionOperationJpaRepository
        extends JpaRepository<AccountDeletionOperationEntity, UUID> {

    /** Finds a deletion operation by operation ID and user ownership. */
    Optional<AccountDeletionOperationEntity> findByIdAndUserId(UUID id, UUID userId);

    /** Finds a deletion operation by user ID and idempotency key for replay detection. */
    Optional<AccountDeletionOperationEntity> findByUserIdAndIdempotencyKey(
            UUID userId, String idempotencyKey);
}
