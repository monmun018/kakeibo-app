package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptState;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA and JDBC implementation of {@link ReceiptRepository}. */
@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptRepository implements ReceiptRepository {

    private final ReceiptJpaRepository jpaRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public Optional<Receipt> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<Receipt> findByIdAndOwnerId(UUID id, UUID ownerId) {
        return jpaRepository.findByIdAndOwnerId(id, ownerId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<Receipt> findByIdAndOwnerIdForUpdate(UUID id, UUID ownerId) {
        return jpaRepository
                .findByIdAndOwnerIdForUpdate(id, ownerId)
                .map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<Receipt> findByIdForUpdate(UUID id) {
        return jpaRepository.findByIdForUpdate(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<Receipt> findPage(
            UUID ownerId,
            ReceiptState state,
            OffsetDateTime cursorCreatedAt,
            UUID cursorId,
            int limit) {
        String stateStr = state != null ? state.name() : null;
        return jpaRepository.findListPage(ownerId, stateStr, cursorCreatedAt, cursorId, limit).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public Map<ReceiptState, Long> countByStateForOwner(UUID ownerId) {
        Map<ReceiptState, Long> counts = new HashMap<>();
        for (ReceiptState s : ReceiptState.values()) {
            counts.put(s, 0L);
        }
        List<Object[]> rows = jpaRepository.countByStateForOwner(ownerId);
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] != null) {
                try {
                    ReceiptState state = ReceiptState.valueOf(row[0].toString());
                    long count = ((Number) row[1]).longValue();
                    counts.put(state, count);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return counts;
    }

    @Override
    public Receipt save(Receipt receipt) {
        Optional<ReceiptEntity> existingOpt = jpaRepository.findById(receipt.getId());
        ReceiptEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptEntity entity = ReceiptEntityMapper.toEntity(receipt);
            if (entity.getVersion() != null && entity.getVersion() == 0L) {
                entity.setVersion(null);
            }
            entity.setNew(true);
            entityManager.persist(entity);
            saved = entity;
        } else {
            ReceiptEntity existing = existingOpt.get();
            ReceiptEntityMapper.copyToEntity(receipt, existing);
            entityManager.flush();
            saved = existing;
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public void flush() {
        jpaRepository.flush();
    }

    @Override
    public Optional<LockedReceiptDraft> lockReceiptWithDraft(UUID receiptId) {
        String lockSql =
                """
                SELECT r.id, r.owner_id, r.state, r.version,
                       d.id AS draft_id, d.version AS draft_version
                FROM receipts r
                JOIN receipt_drafts d ON r.id = d.receipt_id
                WHERE r.id = ?
                FOR UPDATE OF r, d
                """;
        List<Map<String, Object>> lockedRows = jdbcTemplate.queryForList(lockSql, receiptId);
        if (lockedRows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> row = lockedRows.get(0);
        return Optional.of(
                new LockedReceiptDraft(
                        (UUID) row.get("id"),
                        (UUID) row.get("owner_id"),
                        (String) row.get("state"),
                        ((Number) row.get("version")).longValue(),
                        (UUID) row.get("draft_id"),
                        ((Number) row.get("draft_version")).longValue()));
    }

    @Override
    public void markPosted(UUID receiptId) {
        jdbcTemplate.update(
                "UPDATE receipts SET state = 'POSTED', version = version + 1, updated_at = NOW() WHERE id = ?",
                receiptId);
    }
}
