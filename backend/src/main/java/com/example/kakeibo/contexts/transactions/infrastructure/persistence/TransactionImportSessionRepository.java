package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionImportSessionRepository
    extends JpaRepository<TransactionImportSessionEntity, UUID> {

  Optional<TransactionImportSessionEntity> findByIdAndUser_IdAndExpiresAtAfter(
      UUID id, UUID userId, OffsetDateTime now);

  Optional<TransactionImportSessionEntity> findByIdAndUser_Id(UUID id, UUID userId);

  Page<TransactionImportSessionEntity> findByUser_IdOrderByCreatedAtDesc(
      UUID userId, Pageable pageable);

  void deleteByExpiresAtBefore(OffsetDateTime cutoff);
}
