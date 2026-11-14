package kakeibo.contexts.imports.application.mufg;

import java.util.List;
import java.util.UUID;

/**
 * Outcome of committing a validated MUFG CSV import batch, including commit/skip counts, created
 * transaction identifiers, and whether {@code sourceRecoveryPending} requires asynchronous source
 * metadata reconciliation.
 */
public record MufgCommitResult(
        int committedCount,
        int skippedDuplicateCount,
        boolean sourceRecoveryPending,
        List<UUID> transactionIds) {

    /** Creates a commit result with {@code sourceRecoveryPending} defaulting to {@code false}. */
    public MufgCommitResult(
            int committedCount, int skippedDuplicateCount, List<UUID> transactionIds) {
        this(committedCount, skippedDuplicateCount, false, transactionIds);
    }
}
