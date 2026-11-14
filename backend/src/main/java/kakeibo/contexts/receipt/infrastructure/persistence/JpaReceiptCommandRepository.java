package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptCommandRepository;
import kakeibo.contexts.receipt.domain.ReceiptCommand;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA and JDBC implementation of {@link ReceiptCommandRepository}. */
@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptCommandRepository implements ReceiptCommandRepository {

    private final ReceiptCommandJpaRepository jpaRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public Optional<ReceiptCommand> findByOwnerIdAndIdempotencyKey(
            UUID ownerId, String idempotencyKey) {
        return jpaRepository
                .findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey)
                .map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public ReceiptCommand save(ReceiptCommand command) {
        Optional<ReceiptCommandEntity> existingOpt = jpaRepository.findById(command.getId());
        ReceiptCommandEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptCommandEntity entity = ReceiptEntityMapper.toEntity(command);
            entityManager.persist(entity);
            saved = entity;
        } else {
            ReceiptCommandEntity existing = existingOpt.get();
            ReceiptEntityMapper.copyToEntity(command, existing);
            saved = existing;
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public boolean tryInsertStarted(
            UUID ownerId, String idempotencyKey, String commandType, String requestHash) {
        int inserted =
                jdbcTemplate.update(
                        """
                        INSERT INTO receipt_commands (id, owner_id, idempotency_key, command_type, request_hash, status, created_at, updated_at)
                        VALUES (uuidv7(), ?, ?, ?, ?, 'STARTED', NOW(), NOW())
                        ON CONFLICT (owner_id, idempotency_key) DO NOTHING
                        """,
                        ownerId,
                        idempotencyKey,
                        commandType,
                        requestHash);
        return inserted > 0;
    }

    @Override
    public void markSucceeded(UUID ownerId, String idempotencyKey, String storedResponseJson) {
        jdbcTemplate.update(
                """
                UPDATE receipt_commands
                SET status = 'SUCCEEDED',
                    stored_response = ?::jsonb,
                    updated_at = NOW()
                WHERE owner_id = ? AND idempotency_key = ?
                """,
                storedResponseJson,
                ownerId,
                idempotencyKey);
    }
}
