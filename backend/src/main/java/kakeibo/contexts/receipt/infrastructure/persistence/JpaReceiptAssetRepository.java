package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptAssetRepository implements ReceiptAssetRepository {

    private final ReceiptAssetJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptAsset> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<ReceiptAsset> findByReceiptIdOrderByOrdinalAsc(UUID receiptId) {
        return jpaRepository.findByReceiptIdOrderByOrdinalAsc(receiptId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public ReceiptAsset save(ReceiptAsset asset) {
        Optional<ReceiptAssetEntity> existingOpt = jpaRepository.findById(asset.getId());
        ReceiptAssetEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptAssetEntity entity = ReceiptEntityMapper.toEntity(asset);
            entityManager.persist(entity);
            saved = entity;
        } else {
            saved = existingOpt.get();
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public List<ReceiptAsset> saveAll(List<ReceiptAsset> assets) {
        return assets.stream().map(this::save).toList();
    }
}
