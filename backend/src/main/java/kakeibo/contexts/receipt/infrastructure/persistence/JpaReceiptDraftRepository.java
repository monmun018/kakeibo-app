package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA and JDBC implementation of {@link ReceiptDraftRepository}. */
@Repository
@Transactional
@RequiredArgsConstructor
public class JpaReceiptDraftRepository implements ReceiptDraftRepository {

    private final ReceiptDraftJpaRepository jpaRepository;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;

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

    @Override
    public void markConfirmedByReceiptId(
            UUID receiptId,
            String merchantName,
            LocalDate transactionDate,
            String currency,
            BigDecimal totalAmount,
            UUID accountId,
            UUID categoryId,
            String note) {
        jdbcTemplate.update(
                """
                UPDATE receipt_drafts
                SET status = 'CONFIRMED',
                    version = version + 1,
                    merchant_name = ?,
                    transaction_date = ?,
                    currency = ?,
                    total_amount = ?,
                    account_id = ?,
                    category_id = ?,
                    note = ?,
                    updated_at = NOW()
                WHERE receipt_id = ?
                """,
                merchantName,
                transactionDate,
                currency,
                totalAmount,
                accountId,
                categoryId,
                note,
                receiptId);
    }
}
