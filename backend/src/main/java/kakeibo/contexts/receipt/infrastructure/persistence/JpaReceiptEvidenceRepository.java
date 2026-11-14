package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptEvidenceRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptEvidence;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptEvidenceRepository implements ReceiptEvidenceRepository {

    private final ReceiptEvidenceJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptEvidence> findById(UUID id) {
        return jpaRepository.findById(id).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public List<ReceiptEvidence> findByExtractionId(UUID extractionId) {
        return jpaRepository.findByExtractionId(extractionId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<ReceiptEvidence> findByReceiptId(UUID receiptId) {
        return jpaRepository.findByReceiptId(receiptId).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public List<ReceiptEvidence> findByReceiptIdAndFieldPath(UUID receiptId, String fieldPath) {
        return jpaRepository.findByReceiptIdAndFieldPath(receiptId, fieldPath).stream()
                .map(ReceiptEntityMapper::toDomain)
                .toList();
    }

    @Override
    public ReceiptEvidence save(ReceiptEvidence evidence) {
        Optional<ReceiptEvidenceEntity> existingOpt = jpaRepository.findById(evidence.getId());
        ReceiptEvidenceEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptEvidenceEntity entity = ReceiptEntityMapper.toEntity(evidence);
            entityManager.persist(entity);
            saved = entity;
        } else {
            saved = existingOpt.get();
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public List<ReceiptEvidence> saveAll(List<ReceiptEvidence> evidenceList) {
        return evidenceList.stream().map(this::save).toList();
    }

    @Override
    public void deleteAll(List<ReceiptEvidence> evidenceList) {
        List<ReceiptEvidenceEntity> entities =
                evidenceList.stream().map(ReceiptEntityMapper::toEntity).toList();
        jpaRepository.deleteAll(entities);
    }
}
