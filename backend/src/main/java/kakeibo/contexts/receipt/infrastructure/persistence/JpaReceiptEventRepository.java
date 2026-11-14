package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptEventRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptEventRepository implements ReceiptEventRepository {

    private final ReceiptEventJpaRepository jpaRepository;
    private final EntityManager entityManager;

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
}
