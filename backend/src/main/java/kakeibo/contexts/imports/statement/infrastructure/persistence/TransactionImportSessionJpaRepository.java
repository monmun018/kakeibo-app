package kakeibo.contexts.imports.statement.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Provides Spring Data access to retained Statement Import session rows. */
public interface TransactionImportSessionJpaRepository
        extends JpaRepository<TransactionImportSessionEntity, UUID> {

    /** Finds a user-owned preview only while its retention window remains active. */
    Optional<TransactionImportSessionEntity> findByIdAndUserIdAndExpiresAtAfter(
            UUID id, UUID userId, OffsetDateTime now);

    /** Finds a retained session by identity and owner. */
    Optional<TransactionImportSessionEntity> findByIdAndUserId(UUID id, UUID userId);

    /** Pages a user's retained sessions in reverse creation order. */
    Page<TransactionImportSessionEntity> findByUserIdOrderByCreatedAtDesc(
            UUID userId, Pageable pageable);

    /** Deletes all sessions older than the supplied retention cutoff. */
    void deleteByExpiresAtBefore(OffsetDateTime cutoff);
}
