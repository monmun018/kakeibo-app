package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data JPA repository for account source cleanups. */
public interface AccountSourceCleanupJpaRepository
        extends JpaRepository<AccountSourceCleanupEntity, UUID> {

    /** Finds cleanup entities by lifecycle status ordered chronologically. */
    List<AccountSourceCleanupEntity> findByStatusOrderByCreatedAtAsc(
            AccountSourceCleanupStatus status, Pageable pageable);
}
