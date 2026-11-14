package kakeibo.contexts.imports.infrastructure.mongo;

import java.time.OffsetDateTime;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountCommandService.AccountSourceCleanupRequested;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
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

    private final AccountCommandService accountCommands;
    private final BankSourceRegistry sourceRegistry;
    private final TransactionQueryService transactionQueries;

    /** Constructs the cleanup task with Ledger account cleanup, MongoDB source registry, and transaction query contracts. */
    public AccountSourceCleanupTask(
            AccountCommandService accountCommands,
            BankSourceRegistry sourceRegistry,
            TransactionQueryService transactionQueries) {
        this.accountCommands = accountCommands;
        this.sourceRegistry = sourceRegistry;
        this.transactionQueries = transactionQueries;
    }

    /** Attempts cleanup immediately after the account deletion transaction commits. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handleCleanupRequested(AccountSourceCleanupRequested event) {
        accountCommands.findPendingSourceCleanup(event.cleanupId()).ifPresent(this::attemptCleanup);
    }

    /** Retries pending cleanup jobs periodically so transient MongoDB or process failures recover. */
    @Scheduled(fixedDelayString = "${kakeibo.account.source-cleanup-delay-ms:60000}")
    @Transactional
    public void runCleanupRetries() {
        for (AccountSourceCleanupRequested cleanup :
                accountCommands.findPendingSourceCleanups(CLEANUP_BATCH_SIZE)) {
            attemptCleanup(cleanup);
        }
    }

    /**
     * Purges external source documents matching user and account IDs, then marks the task completed.
     */
    private void attemptCleanup(AccountSourceCleanupRequested cleanup) {
        try {
            sourceRegistry.purgeByAccountId(
                    cleanup.userId(),
                    cleanup.accountId(),
                    transactionQueries.findReferencedSourceDocumentRefs(cleanup.userId()));
            accountCommands.markSourceCleanupCompleted(cleanup.cleanupId(), OffsetDateTime.now());
        } catch (Exception ex) {
            log.warn(
                    "Account source document cleanup remains pending for account {} and will be retried",
                    cleanup.accountId(),
                    ex);
        }
    }
}
