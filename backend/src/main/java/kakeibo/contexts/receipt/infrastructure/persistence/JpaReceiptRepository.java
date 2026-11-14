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
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptRepository implements ReceiptRepository {

    private final ReceiptJpaRepository jpaRepository;
    private final EntityManager entityManager;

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
}
