package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptPosting;
import kakeibo.contexts.receipt.domain.ReceiptPostingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA and JDBC implementation of {@link ReceiptPostingRepository}. */
@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptPostingRepository implements ReceiptPostingRepository {

    private final ReceiptPostingJpaRepository jpaRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public Optional<ReceiptPosting> findByReceiptId(UUID receiptId) {
        return jpaRepository.findById(receiptId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public Optional<ReceiptPosting> findByTransactionId(UUID transactionId) {
        return jpaRepository.findByTransactionId(transactionId).map(ReceiptEntityMapper::toDomain);
    }

    @Override
    public ReceiptPosting save(ReceiptPosting posting) {
        Optional<ReceiptPostingEntity> existingOpt = jpaRepository.findById(posting.getReceiptId());
        ReceiptPostingEntity saved;
        if (existingOpt.isEmpty()) {
            ReceiptPostingEntity entity = ReceiptEntityMapper.toEntity(posting);
            entityManager.persist(entity);
            saved = entity;
        } else {
            saved = existingOpt.get();
        }
        return ReceiptEntityMapper.toDomain(saved);
    }

    @Override
    public void insertPosting(
            UUID receiptId,
            UUID transactionId,
            long confirmedVersion,
            String confirmedSnapshotJson) {
        jdbcTemplate.update(
                """
                INSERT INTO receipt_postings (receipt_id, transaction_id, confirmed_version, confirmed_snapshot, created_at)
                VALUES (?, ?, ?, ?::jsonb, NOW())
                """,
                receiptId,
                transactionId,
                confirmedVersion,
                confirmedSnapshotJson);
    }
}
