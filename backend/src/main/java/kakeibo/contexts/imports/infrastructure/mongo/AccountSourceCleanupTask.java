package kakeibo.contexts.imports.infrastructure.mongo;

import java.time.OffsetDateTime;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import kakeibo.contexts.ledger.account.application.AccountCommandService.AccountSourceCleanupRequested;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanup;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Completes raw source document cleanup after permanent account deletion PostgreSQL commit and
 * durably retries failures.
 */
@Component
public class AccountSourceCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(AccountSourceCleanupTask.class);
    private static final int CLEANUP_BATCH_SIZE = 50;

    private final AccountSourceCleanupRepository sourceCleanups;
    private final BankSourceRegistryPort sourceRegistry;
    private final kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository
            transactionSources;

    /** Constructs the cleanup task with domain cleanup storage and MongoDB registry port. */
    public AccountSourceCleanupTask(
            AccountSourceCleanupRepository sourceCleanups,
            BankSourceRegistryPort sourceRegistry,
            kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository transactionSources) {
        this.sourceCleanups = sourceCleanups;
        this.sourceRegistry = sourceRegistry;
        this.transactionSources = transactionSources;
    }

    /** Attempts cleanup immediately after the account deletion transaction commits. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handleCleanupRequested(AccountSourceCleanupRequested event) {
        sourceCleanups
                .findById(event.cleanupId())
                .filter(AccountSourceCleanup::isPending)
                .ifPresent(this::attemptCleanup);
    }

    /** Retries pending cleanup jobs periodically so transient MongoDB or process failures recover. */
    @Scheduled(fixedDelayString = "${kakeibo.account.source-cleanup-delay-ms:60000}")
    @Transactional
    public void runCleanupRetries() {
        for (AccountSourceCleanup cleanup : sourceCleanups.findPendingCleanups(CLEANUP_BATCH_SIZE)) {
            attemptCleanup(cleanup);
        }
    }

    /**
     * Purges external source documents matching user and account IDs, then marks the task completed.
     */
    private void attemptCleanup(AccountSourceCleanup cleanup) {
        try {
            sourceRegistry.purgeByAccountId(
                    cleanup.userId(),
                    cleanup.accountId(),
                    transactionSources.findReferencedSourceDocumentRefs(cleanup.userId()));
            sourceCleanups.save(cleanup.markCompleted(OffsetDateTime.now()));
        } catch (Exception ex) {
            log.warn(
                    "Account source document cleanup remains pending for account {} and will be retried",
                    cleanup.accountId(),
                    ex);
        }
    }
}
