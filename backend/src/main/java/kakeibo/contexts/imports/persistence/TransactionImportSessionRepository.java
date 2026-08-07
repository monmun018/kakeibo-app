package kakeibo.contexts.imports.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionImportSessionRepository
    extends JpaRepository<TransactionImportSessionEntity, UUID> {

  Optional<TransactionImportSessionEntity> findByIdAndUserIdAndExpiresAtAfter(
      UUID id, UUID userId, OffsetDateTime now);

  Optional<TransactionImportSessionEntity> findByIdAndUserId(UUID id, UUID userId);

  Page<TransactionImportSessionEntity> findByUserIdOrderByCreatedAtDesc(
      UUID userId, Pageable pageable);

  void deleteByExpiresAtBefore(OffsetDateTime cutoff);
}
