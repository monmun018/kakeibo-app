package kakeibo.contexts.dataportability.backup.infrastructure;

import java.time.OffsetDateTime;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreSourceCleanupRequested;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Completes clean-restore source cleanup after PostgreSQL commit and durably retries failures. */
@Component
public class RestoreSourceCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(RestoreSourceCleanupTask.class);
    private static final int CLEANUP_BATCH_SIZE = 50;

    private final RestoreSessionRepository restoreSessions;
    private final BankSourceRegistryPort sourceRegistry;

    /** Constructs the cleanup task with restore state and source registry ports. */
    public RestoreSourceCleanupTask(
            RestoreSessionRepository restoreSessions, BankSourceRegistryPort sourceRegistry) {
        this.restoreSessions = restoreSessions;
        this.sourceRegistry = sourceRegistry;
    }

    /** Attempts cleanup immediately after the clean-restore PostgreSQL transaction commits. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handleCleanupRequested(RestoreSourceCleanupRequested event) {
        restoreSessions
                .findById(event.sessionId())
                .filter(session -> session.status() == RestoreStatus.CLEANUP_PENDING)
                .ifPresent(this::attemptCleanup);
    }

    /** Retries persisted cleanup work so transient MongoDB or process failures are recoverable. */
    @Scheduled(fixedDelayString = "${kakeibo.restore.source-cleanup-delay-ms:60000}")
    @Transactional
    public void runCleanupRetries() {
        for (RestoreSession session : restoreSessions.findCleanupPendingSessions(CLEANUP_BATCH_SIZE)) {
            attemptCleanup(session);
        }
    }

    /** Purges only the captured source-document versions and then completes the session. */
    private void attemptCleanup(RestoreSession session) {
        try {
            // Step 1: Exact ID + creation-version matching protects imports created after the restore.
            sourceRegistry.purgeSourceDocumentVersions(
                    session.userId(), session.cleanupSourceDocumentVersions());

            // Step 2: Record terminal success only after Mongo accepted the cleanup operation.
            restoreSessions.save(session.markCommitted(session.strategy(), OffsetDateTime.now()));
        } catch (Exception ex) {
            log.warn(
                    "Restore source cleanup remains pending for session {} and will be retried",
                    session.id(),
                    ex);
        }
    }
}
