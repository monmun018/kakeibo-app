package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftItem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptDraftItemRepository implements ReceiptDraftItemRepository {

    private final ReceiptDraftItemJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptDraftItem> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<ReceiptDraftItem> findByDraftIdOrderByOrdinalAsc(UUID draftId) {
        return jpaRepository.findByDraftIdOrderByOrdinalAsc(draftId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public ReceiptDraftItem save(ReceiptDraftItem item) {
        Optional<ReceiptDraftItemEntity> existingOpt = jpaRepository.findById(item.getId());
        ReceiptDraftItemEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptDraftItemEntity entity = ReceiptEntityMapper.toEntity(item);
            entityManager.persist(entity);
            saved = entity;
        } else {
            saved = existingOpt.get();
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public List<ReceiptDraftItem> saveAll(List<ReceiptDraftItem> items) {
        return items.stream().map(this::save).toList();
    }

    @Override
    public void deleteByDraftId(UUID draftId) {
        jpaRepository.deleteByDraftId(draftId);
    }

    @Override
    public void deleteAll(List<ReceiptDraftItem> items) {
        List<ReceiptDraftItemEntity> entities =
                items.stream().map(ReceiptEntityMapper::toEntity).toList();
        jpaRepository.deleteAll(entities);
    }
}
