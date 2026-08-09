package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;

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
    int remainingMessageBudget) {}
