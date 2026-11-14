package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Provides Spring Data access to persisted account rows. */
public interface AccountJpaRepository extends JpaRepository<AccountEntity, UUID> {
    /** Returns account row by ID and user ID if present. */
    Optional<AccountEntity> findByIdAndUserId(UUID id, UUID userId);

    /** Returns account rows owned by a user. */
    List<AccountEntity> findByUserId(UUID userId);

    /** Returns active (unarchived) account rows owned by a user. */
    List<AccountEntity> findByUserIdAndArchivedAtIsNull(UUID userId);

    /** Returns archived account rows owned by a user. */
    List<AccountEntity> findByUserIdAndArchivedAtIsNotNull(UUID userId);

    /** Removes all accounts belonging to a user. */
    long deleteByUserId(UUID userId);
}
