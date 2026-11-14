package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptPageRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptPage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptPageRepository implements ReceiptPageRepository {

    private final ReceiptPageJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptPage> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<ReceiptPage> findByReceiptIdOrderByReceiptPageOrdinalAsc(UUID receiptId) {
        return jpaRepository.findByReceiptIdOrderByReceiptPageOrdinalAsc(receiptId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<ReceiptPage> findByAssetIdOrderByPageNumberAsc(UUID assetId) {
        return jpaRepository.findByAssetIdOrderByPageNumberAsc(assetId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public ReceiptPage save(ReceiptPage page) {
        Optional<ReceiptPageEntity> existingOpt = jpaRepository.findById(page.getId());
        ReceiptPageEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptPageEntity entity = ReceiptEntityMapper.toEntity(page);
            entityManager.persist(entity);
            saved = entity;
        } else {
            saved = existingOpt.get();
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public List<ReceiptPage> saveAll(List<ReceiptPage> pages) {
        return pages.stream().map(this::save).toList();
    }
}
