package kakeibo.contexts.ledger.transaction.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Requests an imported Ledger entry whose currency and direction are derived from locked account
 * and category facts at write time.
 */
public record RecordCategorizedImportedTransactionCommand(
        UUID userId,
        UUID accountId,
        UUID categoryId,
        BigDecimal amount,
        LocalDate transactionDate,
        String counterpartyName,
        String note,
        boolean userEdited,
        String idempotencyKey,
        OffsetDateTime acceptedAt,
        SourceDetails source) {

    /** Application-boundary source attribution converted to Ledger domain provenance on write. */
    public record SourceDetails(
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
            OffsetDateTime lastSeenAt) {}
}
