package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanup;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

/** JPA implementation of {@link AccountSourceCleanupRepository}. */
@Repository
public class JpaAccountSourceCleanupRepository implements AccountSourceCleanupRepository {

    private final AccountSourceCleanupJpaRepository jpaRepository;

    /** Constructs the repository with Spring Data JPA access. */
    public JpaAccountSourceCleanupRepository(AccountSourceCleanupJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public AccountSourceCleanup save(AccountSourceCleanup cleanup) {
        AccountSourceCleanupEntity entity = toEntity(cleanup);
        AccountSourceCleanupEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<AccountSourceCleanup> findById(UUID id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public List<AccountSourceCleanup> findPendingCleanups(int limit) {
        return jpaRepository
                .findByStatusOrderByCreatedAtAsc(
                        AccountSourceCleanupStatus.PENDING, PageRequest.of(0, limit))
                .stream()
                .map(this::toDomain)
                .toList();
    }

    private AccountSourceCleanupEntity toEntity(AccountSourceCleanup domain) {
        AccountSourceCleanupEntity entity = new AccountSourceCleanupEntity();
        entity.setId(domain.id());
        entity.setUserId(domain.userId());
        entity.setAccountId(domain.accountId());
        entity.setStatus(domain.status());
        entity.setCreatedAt(domain.createdAt());
        entity.setCompletedAt(domain.completedAt());
        return entity;
    }

    private AccountSourceCleanup toDomain(AccountSourceCleanupEntity entity) {
        return new AccountSourceCleanup(
                entity.getId(),
                entity.getUserId(),
                entity.getAccountId(),
                entity.getStatus(),
                entity.getCreatedAt(),
                entity.getCompletedAt());
    }
}
