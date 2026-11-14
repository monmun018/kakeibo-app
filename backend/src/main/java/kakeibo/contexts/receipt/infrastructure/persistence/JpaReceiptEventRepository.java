package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptEventRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA and JDBC implementation of {@link ReceiptEventRepository}. */
@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptEventRepository implements ReceiptEventRepository {

    private final ReceiptEventJpaRepository jpaRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public List<ReceiptEvent> findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(
            UUID ownerId, Long afterSequence) {
        return jpaRepository
                .findByOwnerIdAndSequenceGreaterThanOrderBySequenceAsc(ownerId, afterSequence)
                .stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<ReceiptEvent> findUnpublishedEvents() {
        return jpaRepository.findUnpublishedEvents().stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public ReceiptEvent save(ReceiptEvent event) {
        Optional<ReceiptEventEntity> existingOpt = jpaRepository.findById(event.getId());
        ReceiptEventEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptEventEntity entity = ReceiptEntityMapper.toEntity(event);
            entityManager.persist(entity);
            saved = entity;
        } else {
            ReceiptEventEntity existing = existingOpt.get();
            ReceiptEntityMapper.copyToEntity(event, existing);
            saved = existing;
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public Optional<ReceiptEvent> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public long allocateNextSequence(UUID ownerId) {
        String sql =
                """
                INSERT INTO receipt_event_cursors (owner_id, last_sequence, updated_at)
                VALUES (?, 1, NOW())
                ON CONFLICT (owner_id) DO UPDATE
                SET last_sequence = receipt_event_cursors.last_sequence + 1,
                    updated_at = NOW()
                RETURNING last_sequence
                """;
        Long nextSeq = jdbcTemplate.queryForObject(sql, Long.class, ownerId);
        return nextSeq != null ? nextSeq : 1L;
    }

    @Override
    public void upsertCursorSequence(UUID ownerId, long sequence) {
        String sql =
                """
                INSERT INTO receipt_event_cursors (owner_id, last_sequence, updated_at)
                VALUES (?, ?, NOW())
                ON CONFLICT (owner_id) DO UPDATE
                SET last_sequence = EXCLUDED.last_sequence,
                    updated_at = NOW()
                """;
        jdbcTemplate.update(sql, ownerId, sequence);
    }

    @Override
    public Optional<Long> findLastCursorSequence(UUID ownerId) {
        List<Long> rows =
                jdbcTemplate.queryForList(
                        "SELECT last_sequence FROM receipt_event_cursors WHERE owner_id = ?",
                        Long.class,
                        ownerId);
        if (rows.isEmpty() || rows.get(0) == null) {
            return Optional.empty();
        }
        return Optional.of(rows.get(0));
    }

    @Override
    public long findMaxSequenceByOwnerId(UUID ownerId) {
        Long maxSeq =
                jdbcTemplate.queryForObject(
                        "SELECT coalesce(max(sequence), 0) FROM receipt_events WHERE owner_id = ?",
                        Long.class,
                        ownerId);
        return maxSeq != null ? maxSeq : 0L;
    }

    @Override
    public List<ReceiptEvent> findByOwnerIdAndSequenceRange(
            UUID ownerId, long afterSequence, long upToSequence) {
        return jpaRepository
                .findByOwnerIdAndSequenceGreaterThanAndSequenceLessThanEqualOrderBySequenceAsc(
                        ownerId, afterSequence, upToSequence)
                .stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }
}
