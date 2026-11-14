package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptExtractionRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptExtraction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptExtractionRepository implements ReceiptExtractionRepository {

    private final ReceiptExtractionJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptExtraction> findByRunId(UUID runId) {
        return jpaRepository.findByRunId(runId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<ReceiptExtraction> findByReceiptId(UUID receiptId) {
        return jpaRepository.findByReceiptId(receiptId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public ReceiptExtraction save(ReceiptExtraction extraction) {
        Optional<ReceiptExtractionEntity> existingOpt = jpaRepository.findById(extraction.getId());
        ReceiptExtractionEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptExtractionEntity entity = ReceiptEntityMapper.toEntity(extraction);
            entityManager.persist(entity);
            saved = entity;
        } else {
            saved = existingOpt.get();
        }
        return ReceiptEntityMapper.toDomain(saved);
    }
}
