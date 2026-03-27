package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerCommandRepository extends JpaRepository<LedgerCommandEntity, UUID> {

    Optional<LedgerCommandEntity> findByUserIdAndCommandKey(UUID userId, String commandKey);
}
