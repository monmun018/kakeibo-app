package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptDraftRevisionRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftRevision;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptDraftRevisionRepository implements ReceiptDraftRevisionRepository {

    private final ReceiptDraftRevisionJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public List<ReceiptDraftRevision> findByDraftIdOrderByVersionDesc(UUID draftId) {
        return jpaRepository.findByDraftIdOrderByVersionDesc(draftId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public Optional<ReceiptDraftRevision> findByDraftIdAndVersion(UUID draftId, Long version) {
        return jpaRepository
                .findByDraftIdAndVersion(draftId, version)
                .map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public ReceiptDraftRevision save(ReceiptDraftRevision revision) {
        Optional<ReceiptDraftRevisionEntity> existingOpt = jpaRepository.findById(revision.getId());
        ReceiptDraftRevisionEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptDraftRevisionEntity entity = ReceiptEntityMapper.toEntity(revision);
            entityManager.persist(entity);
            saved = entity;
        } else {
            saved = existingOpt.get();
        }
        return ReceiptEntityMapper.toDomain(saved);
    }
}
