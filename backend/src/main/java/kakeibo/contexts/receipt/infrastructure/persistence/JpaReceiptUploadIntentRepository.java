package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptUploadIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptUploadIntentRepository implements ReceiptUploadIntentRepository {

    private final ReceiptUploadIntentJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptUploadIntent> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<ReceiptUploadIntent> findByReceiptIdOrderByOrdinalAsc(UUID receiptId) {
        return jpaRepository.findByReceiptIdOrderByOrdinalAsc(receiptId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public Optional<ReceiptUploadIntent> findByReceiptIdAndOrdinal(UUID receiptId, Integer ordinal) {
        return jpaRepository
                .findByReceiptIdAndOrdinal(receiptId, ordinal)
                .map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public ReceiptUploadIntent save(ReceiptUploadIntent intent) {
        Optional<ReceiptUploadIntentEntity> existingOpt = jpaRepository.findById(intent.getId());
        ReceiptUploadIntentEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptUploadIntentEntity entity = ReceiptEntityMapper.toEntity(intent);
            entityManager.persist(entity);
            saved = entity;
        } else {
            ReceiptUploadIntentEntity existing = existingOpt.get();
            ReceiptEntityMapper.copyToEntity(intent, existing);
            saved = existing;
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public List<ReceiptUploadIntent> saveAll(List<ReceiptUploadIntent> intents) {
        return intents.stream().map(this::save).toList();
    }
}
