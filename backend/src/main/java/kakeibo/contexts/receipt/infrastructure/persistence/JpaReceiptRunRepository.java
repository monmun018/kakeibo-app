package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptRunRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptRunState;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptRunRepository implements ReceiptRunRepository {

    private final ReceiptRunJpaRepository jpaRepository;
    private final EntityManager entityManager;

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
}
