package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptRepository;
import kakeibo.contexts.receipt.domain.model.Receipt;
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
    public java.util.List<Receipt> findPage(
            UUID ownerId,
            kakeibo.contexts.receipt.domain.model.ReceiptState state,
            java.time.OffsetDateTime cursorCreatedAt,
            UUID cursorId,
            int limit) {
        String stateStr = state != null ? state.name() : null;
        return jpaRepository.findListPage(ownerId, stateStr, cursorCreatedAt, cursorId, limit).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public java.util.Map<kakeibo.contexts.receipt.domain.model.ReceiptState, Long>
            countByStateForOwner(UUID ownerId) {
        java.util.Map<kakeibo.contexts.receipt.domain.model.ReceiptState, Long> counts =
                new java.util.HashMap<>();
        for (kakeibo.contexts.receipt.domain.model.ReceiptState s :
                kakeibo.contexts.receipt.domain.model.ReceiptState.values()) {
            counts.put(s, 0L);
        }
        java.util.List<Object[]> rows = jpaRepository.countByStateForOwner(ownerId);
        for (Object[] row : rows) {
            if (row != null && row.length >= 2 && row[0] != null) {
                try {
                    kakeibo.contexts.receipt.domain.model.ReceiptState state =
                            kakeibo.contexts.receipt.domain.model.ReceiptState.valueOf(row[0].toString());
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
