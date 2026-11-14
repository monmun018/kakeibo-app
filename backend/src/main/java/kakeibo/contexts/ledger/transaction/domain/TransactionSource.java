package kakeibo.contexts.ledger.transaction.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Describes the external provenance and deduplication facts of an imported transaction. */
public record TransactionSource(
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
        OffsetDateTime lastSeenAt,
        Short providerCode,
        String sourceDocumentRef,
        Short sourceMode) {

    /**
     * Creates full transaction provenance while defaulting extended provider/source-mode fields
     * ({@code providerCode}, {@code sourceDocumentRef}, {@code sourceMode}) to {@code null}.
     */
    public TransactionSource(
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
        this(
                sourceType,
                provider,
                providerAccountRef,
                providerTransactionId,
                providerPendingId,
                importSessionId,
                sourceFileHash,
                sourceRowHash,
                dedupeKey,
                rawPayloadJson,
                firstSeenAt,
                lastSeenAt,
                null,
                null,
                null);
    }

    /**
     * Creates MUFG {@code bank_csv} provenance and initializes {@code firstSeenAt} and
     * {@code lastSeenAt} to the current timestamp.
     */
    public TransactionSource(Short providerCode, String sourceDocumentRef, Short sourceMode) {
        this(
                "bank_csv",
                "mufg",
                null,
                sourceDocumentRef,
                null,
                null,
                null,
                null,
                sourceDocumentRef,
                null,
                OffsetDateTime.now(),
                OffsetDateTime.now(),
                providerCode,
                sourceDocumentRef,
                sourceMode);
    }

    /** Creates MUFG provenance while retaining the original account used to import the row. */
    public TransactionSource(
            Short providerCode, UUID providerAccountId, String sourceDocumentRef, Short sourceMode) {
        this(
                "bank_csv",
                "mufg",
                providerAccountId != null ? providerAccountId.toString() : null,
                sourceDocumentRef,
                null,
                null,
                null,
                null,
                sourceDocumentRef,
                null,
                OffsetDateTime.now(),
                OffsetDateTime.now(),
                providerCode,
                sourceDocumentRef,
                sourceMode);
    }

    /** Returns the same provenance with only its source-lock mode changed. */
    public TransactionSource withSourceMode(Short nextSourceMode) {
        return new TransactionSource(
                sourceType,
                provider,
                providerAccountRef,
                providerTransactionId,
                providerPendingId,
                importSessionId,
                sourceFileHash,
                sourceRowHash,
                dedupeKey,
                rawPayloadJson,
                firstSeenAt,
                lastSeenAt,
                providerCode,
                sourceDocumentRef,
                nextSourceMode);
    }
}
