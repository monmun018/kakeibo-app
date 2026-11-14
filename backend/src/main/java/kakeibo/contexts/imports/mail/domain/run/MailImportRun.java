package kakeibo.contexts.imports.mail.domain.run;

import java.util.Objects;
import java.util.UUID;

/** Framework-free aggregate that constrains a user-triggered import run lifecycle. */
public final class MailImportRun {
    private final UUID id;
    private final UUID userId;
    private final UUID connectionId;
    private RunStatus status;

    private MailImportRun(UUID id, UUID userId, UUID connectionId) {
        this.id = Objects.requireNonNull(id, "id is required");
        this.userId = Objects.requireNonNull(userId, "userId is required");
        this.connectionId = Objects.requireNonNull(connectionId, "connectionId is required");
        this.status = RunStatus.QUEUED;
    }

    /** Creates a newly queued run; it cannot be processed until it is claimed. */
    public static MailImportRun queued(UUID id, UUID userId, UUID connectionId) {
        return new MailImportRun(id, userId, connectionId);
    }

    /** Applies a legal state transition for a worker that owns this run. */
    public void transitionTo(RunStatus next) {
        if (!isAllowed(status, next))
            throw new IllegalStateException("Invalid run transition from " + status + " to " + next);
        status = next;
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public UUID connectionId() {
        return connectionId;
    }

    public RunStatus status() {
        return status;
    }

    private static boolean isAllowed(RunStatus current, RunStatus next) {
        return (current == RunStatus.QUEUED && next == RunStatus.RUNNING)
                || (current == RunStatus.RUNNING
                        && (next == RunStatus.SUCCEEDED
                                || next == RunStatus.PARTIAL
                                || next == RunStatus.FAILED_RETRYABLE
                                || next == RunStatus.FAILED_PERMANENT
                                || next == RunStatus.TIMED_OUT))
                || (current == RunStatus.FAILED_RETRYABLE && next == RunStatus.QUEUED);
    }
}
