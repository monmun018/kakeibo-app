package com.example.kakeibo.contexts.transactions.application.port;

import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface CanonicalTransactionPort {

    StoredTransaction create(NewTransaction transaction);

    StoredTransaction update(StoredTransaction transaction);

    Optional<StoredTransaction> findActiveById(UUID userId, UUID transactionId);

    Optional<StoredTransaction> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    boolean existsDuplicate(UUID userId, UUID accountId, LocalDate txnDate, BigDecimal amount, String note);

    boolean hasActiveTransactions(UUID userId, UUID accountId);

    BigDecimal calculateAccountNetEffect(UUID accountId);

    SourceMetadata upsertSourceMetadata(SourceMetadata sourceMetadata);

    Optional<SourceMetadata> findSourceMetadata(UUID transactionId);

    record NewTransaction(
            UUID id,
            UUID userId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            ReadTransactionType type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String counterpartyName,
            String note,
            String postingStatus,
            boolean userEdited,
            String idempotencyKey,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime deletedAt) {
    }

    record StoredTransaction(
            UUID id,
            UUID userId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            ReadTransactionType type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String counterpartyName,
            String note,
            String postingStatus,
            boolean userEdited,
            String idempotencyKey,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime deletedAt) {

        public boolean deleted() {
            return deletedAt != null;
        }
    }

    record SourceMetadata(
            UUID transactionId,
            String sourceType,
            String provider,
            String providerAccountRef,
            String providerTransactionId,
            String providerPendingId,
            UUID importSessionId,
            String sourceFileHash,
            String sourceRowHash,
            String dedupeKey,
            String rawPayloadJson,
            OffsetDateTime firstSeenAt,
            OffsetDateTime lastSeenAt) {
    }
}
