package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountBalanceReadModelRepository extends JpaRepository<AccountBalanceReadModelEntity, UUID> {

    Optional<AccountBalanceReadModelEntity> findByUserIdAndAccountId(UUID userId, UUID accountId);

    long deleteByUserIdAndAccountId(UUID userId, UUID accountId);
}
