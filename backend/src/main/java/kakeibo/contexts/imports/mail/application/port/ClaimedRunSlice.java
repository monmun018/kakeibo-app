package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;

/** Fenced lease details a worker must present for every run mutation. */
public record ClaimedRunSlice(
        UUID runId,
        long leaseGeneration,
        UUID leaseOwner,
        OffsetDateTime sliceDeadline,
        UUID userId,
        UUID connectionId,
        String alias,
        ImportWindow window,
        String nextPageToken,
        int processedMessageCount,
        int remainingMessageBudget,
        OffsetDateTime runDeadline,
        int attemptCount,
        OffsetDateTime startedAt) {
    /**
     * Compatibility constructor for callers that have not yet persisted retry/slice timing fields.
     */
    public ClaimedRunSlice(
            UUID runId,
            long leaseGeneration,
            UUID leaseOwner,
            OffsetDateTime sliceDeadline,
            UUID userId,
            UUID connectionId,
            String alias,
            ImportWindow window,
            String nextPageToken,
            int processedMessageCount,
            int remainingMessageBudget) {
        this(
                runId,
                leaseGeneration,
                leaseOwner,
                sliceDeadline,
                userId,
                connectionId,
                alias,
                window,
                nextPageToken,
                processedMessageCount,
                remainingMessageBudget,
                sliceDeadline,
                0,
                sliceDeadline.minusSeconds(60));
    }
}
