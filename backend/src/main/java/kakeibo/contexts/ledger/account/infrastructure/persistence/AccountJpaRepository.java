package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Provides Spring Data access to persisted account rows. */
public interface AccountJpaRepository extends JpaRepository<AccountEntity, UUID> {
  /** Returns account rows owned by a user. */
  List<AccountEntity> findByUserId(UUID userId);

  /** Removes all accounts belonging to a user. */
  long deleteByUserId(UUID userId);
}
