package kakeibo.contexts.imports.infrastructure.mongo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.LedgerTransactionLookup;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort.StaleReconciliationResult;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MongoReservationReconciliationJobTest {

    private BankSourceRegistryPort sourceRegistry;
    private TransactionSourceRepository transactionSources;
    private Clock clock;
    private MongoReservationReconciliationJob job;

    private static final Instant NOW = Instant.parse("2026-08-31T12:00:00Z");

    @BeforeEach
    void setUp() {
        sourceRegistry = mock(BankSourceRegistryPort.class);
        transactionSources = mock(TransactionSourceRepository.class);
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        job = new MongoReservationReconciliationJob(sourceRegistry, transactionSources, clock);
    }

    @Test
    void reconcileStaleReservationsInvokesRegistryWithLedgerLookup() {
        when(sourceRegistry.reconcileStaleReservations(any(), any()))
                .thenReturn(new StaleReconciliationResult(2, 1, 0));

        job.reconcileStaleReservations();

        ArgumentCaptor<Instant> cutoffCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<LedgerTransactionLookup> lookupCaptor =
                ArgumentCaptor.forClass(LedgerTransactionLookup.class);

        verify(sourceRegistry)
                .reconcileStaleReservations(cutoffCaptor.capture(), lookupCaptor.capture());

        assertThat(cutoffCaptor.getValue()).isEqualTo(NOW);

        LedgerTransactionLookup lookup = lookupCaptor.getValue();

        UUID txId = UUID.randomUUID();
        when(transactionSources.findTransactionIdBySourceDocumentRef("doc-1"))
                .thenReturn(Optional.of(txId));
        when(transactionSources.findTransactionIdBySourceDocumentRef("doc-2"))
                .thenReturn(Optional.empty());

        assertThat(lookup.findTransactionIdBySourceDocRef("doc-1")).contains(txId);
        assertThat(lookup.findTransactionIdBySourceDocRef("doc-2")).isEmpty();
    }

    @Test
    void reconcileStaleReservationsCatchesAndSwallowsExceptions() {
        when(sourceRegistry.reconcileStaleReservations(any(), any()))
                .thenThrow(new RuntimeException("Mongo transient failure"));

        // Should not throw
        job.reconcileStaleReservations();

        verify(sourceRegistry).reconcileStaleReservations(eq(NOW), any());
    }
}
