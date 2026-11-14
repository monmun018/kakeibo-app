package kakeibo.contexts.imports.infrastructure.mongo;

import java.time.Clock;
import java.time.Instant;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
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

    private final BankSourceRegistryPort sourceRegistry;
    private final TransactionSourceRepository transactionSources;
    private final Clock clock;

    public MongoReservationReconciliationJob(
            BankSourceRegistryPort sourceRegistry, TransactionSourceRepository transactionSources) {
        this(sourceRegistry, transactionSources, Clock.systemUTC());
    }

    @Autowired
    MongoReservationReconciliationJob(
            BankSourceRegistryPort sourceRegistry,
            TransactionSourceRepository transactionSources,
            Clock clock) {
        this.sourceRegistry = sourceRegistry;
        this.transactionSources = transactionSources;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.bank-imports.mongo.reconciliation-delay-ms:60000}")
    public void reconcileStaleReservations() {
        try {
            Instant cutoff = clock.instant();
            BankSourceRegistryPort.StaleReconciliationResult result =
                    sourceRegistry.reconcileStaleReservations(
                            cutoff, transactionSources::findTransactionIdBySourceDocumentRef);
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
