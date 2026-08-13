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
    OffsetDateTime lastSeenAt) {}
