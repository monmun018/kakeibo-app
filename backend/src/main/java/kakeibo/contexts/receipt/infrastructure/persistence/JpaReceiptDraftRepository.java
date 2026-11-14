package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptDraftRepository implements ReceiptDraftRepository {

    private final ReceiptDraftJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptDraft> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public ReceiptDraft save(ReceiptDraft draft) {
        Optional<ReceiptDraftEntity> existingOpt = jpaRepository.findById(draft.getId());
        ReceiptDraftEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptDraftEntity entity = ReceiptEntityMapper.toEntity(draft);
            if (entity.getVersion() != null && entity.getVersion() == 0L) {
                entity.setVersion(null);
            }
            entity.setNew(true);
            entityManager.persist(entity);
            saved = entity;
        } else {
            ReceiptDraftEntity existing = existingOpt.get();
            ReceiptEntityMapper.copyToEntity(draft, existing);
            entityManager.flush();
            saved = existing;
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public ReceiptDraft saveAndFlush(ReceiptDraft draft) {
        ReceiptDraft saved = save(draft);
        entityManager.flush();
        return saved;
    }

    @Override
    public List<ReceiptDraft> saveAll(List<ReceiptDraft> drafts) {
        List<ReceiptDraftEntity> entities = drafts.stream().map(ReceiptEntityMapper::toEntity).toList();
        return jpaRepository.saveAll(entities).stream().map(ReceiptEntityMapper::toDomain).toList();
    }

    @Override
    public Optional<ReceiptDraft> findByReceiptId(UUID receiptId) {
        return jpaRepository.findByReceiptId(receiptId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<ReceiptDraft> findByReceiptIdForUpdate(UUID receiptId) {
        return jpaRepository.findByReceiptIdForUpdate(receiptId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<ReceiptDraft> findForUpdate(UUID draftId, UUID userId) {
        return jpaRepository.findById(draftId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<ReceiptDraft> findWithRawPayloadsBefore(OffsetDateTime cutoff) {
        return List.of();
    }
}
