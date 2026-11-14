package kakeibo.contexts.imports.infrastructure.mongo;

import java.time.Clock;
import java.time.Instant;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically reconciles stale Mongo bank source reservations whose lease expired. Finalizes
 * reservations if an authoritative ledger transaction exists in Postgres, or marks them as FAILED
 * if no ledger write succeeded.
 */
@Slf4j
@Component
public class MongoReservationReconciliationJob {

    private final BankSourceRegistry sourceRegistry;
    private final TransactionQueryService transactionQueries;
    private final Clock clock;

    /** Creates the reconciliation job using the default UTC clock. */
    public MongoReservationReconciliationJob(
            BankSourceRegistry sourceRegistry, TransactionQueryService transactionQueries) {
        this(sourceRegistry, transactionQueries, Clock.systemUTC());
    }

    @Autowired
    MongoReservationReconciliationJob(
            BankSourceRegistry sourceRegistry,
            TransactionQueryService transactionQueries,
            Clock clock) {
        this.sourceRegistry = sourceRegistry;
        this.transactionQueries = transactionQueries;
        this.clock = clock;
    }

    /** Reconciles stale reservations whose lease has expired against committed Ledger transactions. */
    @Scheduled(fixedDelayString = "${app.bank-imports.mongo.reconciliation-delay-ms:60000}")
    public void reconcileStaleReservations() {
        try {
            Instant cutoff = clock.instant();
            BankSourceRegistry.StaleReconciliationResult result =
                    sourceRegistry.reconcileStaleReservations(
                            cutoff, transactionQueries::findTransactionIdBySourceDocumentRef);
            if (result.recoveredCount() > 0 || result.releasedCount() > 0) {
                log.info(
                        "Reconciled stale Mongo reservations: recovered={}, released={}, mismatch={}",
                        result.recoveredCount(),
                        result.releasedCount(),
                        result.mismatchCount());
            }
        } catch (Exception e) {
            log.error("Failed to reconcile stale Mongo reservations", e);
        }
    }
}
