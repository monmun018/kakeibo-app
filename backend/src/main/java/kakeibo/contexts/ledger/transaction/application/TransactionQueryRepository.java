package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;

/** Exposes direct transaction projections for Ledger and reporting read workflows. */
public interface TransactionQueryRepository {

    /** Returns the current active transaction effect for one account. */
    BigDecimal currentNetEffect(UUID accountId);

    /** Searches active transaction projections using inclusive dates and optional filters. */
    ReadPage search(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            TransactionType type,
            String query,
            int page,
            int size);

    /** Returns all active projections used to build calendar and reporting reads. */
    List<ReadTransactionRow> findForCalendar(
            UUID userId,
            LocalDate fromDate,
            LocalDate toDate,
            UUID accountId,
            UUID categoryId,
            TransactionType type);

    /** Totals visible expenses by category over the inclusive date range. */
    Map<UUID, BigDecimal> expenseTotalsByCategory(UUID userId, LocalDate fromDate, LocalDate toDate);

    /** Finds a single active transaction row by ID. */
    Optional<ReadTransactionRow> findById(UUID userId, UUID transactionId);

    /** Finds full source provenance for an active transaction owned by {@code userId}. */
    Optional<TransactionSource> findOwnedSource(UUID userId, UUID transactionId);

    /** Finds a persisted transaction ID linked to the supplied external source document reference. */
    Optional<UUID> findTransactionIdBySourceDocumentRef(String sourceDocumentRef);

    /** Lists external source document references still referenced by active user transactions. */
    Set<String> findReferencedSourceDocumentRefs(UUID userId);

    /** Carries one page of direct transaction projection rows. */
    record ReadPage(List<ReadTransactionRow> items, int page, int size, long total) {}

    /** Summary of transaction source provenance. */
    record TransactionSourceSummary(
            Short providerCode, String providerKey, String mode, boolean resetAvailable) {}

    /** Carries read-only transaction fields without reconstructing the write aggregate. */
    record ReadTransactionRow(
            UUID transactionId,
            UUID userId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            TransactionType type,
            BigDecimal amount,
            Currency currency,
            LocalDate txnDate,
            String counterpartyName,
            String note,
            String postingStatus,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            TransactionSourceSummary source,
            String originKind,
            UUID originAccountId,
            String originAccountName,
            String originTransferDirection,
            UUID originOperationId,
            OffsetDateTime originConvertedAt) {

        /**
         * Creates a projection row without origin metadata, initializing all {@code origin*} fields
         * to {@code null}.
         */
        public ReadTransactionRow(
                UUID transactionId,
                UUID userId,
                UUID accountId,
                UUID toAccountId,
                UUID categoryId,
                TransactionType type,
                BigDecimal amount,
                Currency currency,
                LocalDate txnDate,
                String counterpartyName,
                String note,
                String postingStatus,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt,
                TransactionSourceSummary source) {
            this(
                    transactionId,
                    userId,
                    accountId,
                    toAccountId,
                    categoryId,
                    type,
                    amount,
                    currency,
                    txnDate,
                    counterpartyName,
                    note,
                    postingStatus,
                    createdAt,
                    updatedAt,
                    source,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }

        /** Creates a legacy projection row with both {@code source} and all {@code origin*} fields absent. */
        public ReadTransactionRow(
                UUID transactionId,
                UUID userId,
                UUID accountId,
                UUID toAccountId,
                UUID categoryId,
                TransactionType type,
                BigDecimal amount,
                Currency currency,
                LocalDate txnDate,
                String counterpartyName,
                String note,
                String postingStatus,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt) {
            this(
                    transactionId,
                    userId,
                    accountId,
                    toAccountId,
                    categoryId,
                    type,
                    amount,
                    currency,
                    txnDate,
                    counterpartyName,
                    note,
                    postingStatus,
                    createdAt,
                    updatedAt,
                    null);
        }
    }
}
