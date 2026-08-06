package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionSourceMetadataRepository
    extends JpaRepository<TransactionSourceMetadataEntity, UUID> {

  Optional<TransactionSourceMetadataEntity> findByTransactionId(UUID transactionId);
}
