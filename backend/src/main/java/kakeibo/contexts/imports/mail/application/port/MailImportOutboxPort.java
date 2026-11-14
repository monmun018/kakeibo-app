package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Inward boundary for durable run queue events written with application state changes. */
public interface MailImportOutboxPort {
    /** Appends the initial queue event in the same transaction as run creation. */
    void appendInitialRunQueued(UUID runId, UUID userId, OffsetDateTime occurredAt);

    /** Appends a fenced continuation event only while the supplied lease is current. */
    boolean appendContinuationQueued(ClaimedRunSlice slice, OffsetDateTime occurredAt);
}
