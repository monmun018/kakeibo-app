package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionCommandRepository
    extends JpaRepository<TransactionCommandEntity, UUID> {

  Optional<TransactionCommandEntity> findByUserIdAndCommandKey(UUID userId, String commandKey);
}
