package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptRunRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA and JDBC implementation of {@link ReceiptRunRepository}. */
@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptRunRepository implements ReceiptRunRepository {

    private final ReceiptRunJpaRepository jpaRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public Optional<ReceiptRun> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<ReceiptRun> findByIdForUpdate(UUID id) {
        return jpaRepository.findByIdForUpdate(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<ReceiptRun> findByReceiptIdOrderByAttemptDesc(UUID receiptId) {
        return jpaRepository.findByReceiptIdOrderByAttemptDesc(receiptId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<ReceiptRun> findExpiredLeases(ReceiptRunState state, OffsetDateTime now) {
        return jpaRepository.findExpiredLeases(state, now).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public ReceiptRun save(ReceiptRun run) {
        Optional<ReceiptRunEntity> existingOpt = jpaRepository.findById(run.getId());
        ReceiptRunEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptRunEntity entity = ReceiptEntityMapper.toEntity(run);
            entityManager.persist(entity);
            saved = entity;
        } else {
            ReceiptRunEntity existing = existingOpt.get();
            ReceiptEntityMapper.copyToEntity(run, existing);
            saved = existing;
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public boolean tryClaimActiveRun(UUID receiptId, UUID expectedRunId, String leaseToken) {
        if (expectedRunId != null) {
            String sql =
                    """
                    UPDATE receipt_runs
                    SET lease_token = ?,
                        lease_expires_at = NOW() + INTERVAL '90 seconds',
                        last_heartbeat_at = NOW(),
                        state = 'RUNNING'
                    WHERE id = (
                        SELECT active_run_id
                        FROM receipts
                        WHERE id = ? AND state = 'PROCESSING'
                    )
                    AND id = ?
                    AND state IN ('QUEUED', 'RUNNING')
                    AND (lease_expires_at IS NULL OR lease_expires_at < NOW())
                    """;
            return jdbcTemplate.update(sql, leaseToken, receiptId, expectedRunId) > 0;
        }

        String sql =
                """
                UPDATE receipt_runs
                SET lease_token = ?,
                    lease_expires_at = NOW() + INTERVAL '90 seconds',
                    last_heartbeat_at = NOW(),
                    state = 'RUNNING'
                WHERE id = (
                    SELECT active_run_id
                    FROM receipts
                    WHERE id = ? AND state = 'PROCESSING'
                )
                AND state IN ('QUEUED', 'RUNNING')
                AND (lease_expires_at IS NULL OR lease_expires_at < NOW())
                """;
        return jdbcTemplate.update(sql, leaseToken, receiptId) > 0;
    }

    @Override
    public boolean extendActiveRunLease(UUID receiptId, String leaseToken) {
        String sql =
                """
                UPDATE receipt_runs
                SET last_heartbeat_at = NOW(),
                    lease_expires_at = NOW() + INTERVAL '90 seconds'
                WHERE receipt_id = ?
                  AND lease_token = ?
                  AND state = 'RUNNING'
                  AND lease_expires_at > NOW()
                  AND id = (SELECT active_run_id FROM receipts WHERE id = ? AND state = 'PROCESSING')
                """;
        return jdbcTemplate.update(sql, receiptId, leaseToken, receiptId) > 0;
    }

    @Override
    public boolean updateActiveRunStage(
            UUID receiptId, UUID runId, String leaseToken, ReceiptRunStage stage) {
        String sql =
                """
                UPDATE receipt_runs
                SET stage = ?,
                    updated_at = NOW()
                WHERE id = ?
                  AND receipt_id = ?
                  AND lease_token = ?
                  AND state = 'RUNNING'
                  AND lease_expires_at > NOW()
                  AND id = (SELECT active_run_id FROM receipts WHERE id = ? AND state = 'PROCESSING')
                """;
        return jdbcTemplate.update(sql, stage.name(), runId, receiptId, leaseToken, receiptId) > 0;
    }

    @Override
    public Optional<LockedReceiptActiveRun> lockReceiptWithActiveRun(UUID receiptId) {
        String fenceSql =
                """
                SELECT r.id AS receipt_id, r.owner_id, r.state AS receipt_state, r.active_run_id, r.version AS receipt_version,
                       run.id AS run_id, run.state AS run_state, run.lease_token, run.lease_expires_at
                FROM receipts r
                JOIN receipt_runs run ON r.active_run_id = run.id
                WHERE r.id = ?
                FOR UPDATE OF r, run
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(fenceSql, receiptId);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> row = rows.get(0);
        Object expiresObj = row.get("lease_expires_at");
        OffsetDateTime leaseExpiresAt = null;
        if (expiresObj instanceof OffsetDateTime odt) {
            leaseExpiresAt = odt;
        } else if (expiresObj instanceof Timestamp ts) {
            leaseExpiresAt = ts.toInstant().atOffset(ZoneOffset.UTC);
        }
        return Optional.of(
                new LockedReceiptActiveRun(
                        (UUID) row.get("receipt_id"),
                        (UUID) row.get("owner_id"),
                        (String) row.get("receipt_state"),
                        (UUID) row.get("active_run_id"),
                        ((Number) row.get("receipt_version")).longValue(),
                        (UUID) row.get("run_id"),
                        (String) row.get("run_state"),
                        (String) row.get("lease_token"),
                        leaseExpiresAt));
    }
}
