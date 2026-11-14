package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptCommandRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptCommand;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptCommandRepository implements ReceiptCommandRepository {

    private final ReceiptCommandJpaRepository jpaRepository;
    private final EntityManager entityManager;

    @Override
    public Optional<ReceiptCommand> findByOwnerIdAndIdempotencyKey(
            UUID ownerId, String idempotencyKey) {
        return jpaRepository
                .findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey)
                .map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public ReceiptCommand save(ReceiptCommand command) {
        Optional<ReceiptCommandEntity> existingOpt = jpaRepository.findById(command.getId());
        ReceiptCommandEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptCommandEntity entity = ReceiptEntityMapper.toEntity(command);
            entityManager.persist(entity);
            saved = entity;
        } else {
            ReceiptCommandEntity existing = existingOpt.get();
            ReceiptEntityMapper.copyToEntity(command, existing);
            saved = existing;
        }
        return ReceiptEntityMapper.toDomain(saved);
    }
}
