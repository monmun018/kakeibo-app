package kakeibo.contexts.imports.infrastructure.mongo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountCommandService.AccountSourceCleanupRequested;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountSourceCleanupTaskTest {

    private AccountCommandService accountCommands;
    private BankSourceRegistry sourceRegistry;
    private AccountSourceCleanupTask cleanupTask;
    private TransactionQueryService transactionQueries;

    @BeforeEach
    void setUp() {
        accountCommands = mock(AccountCommandService.class);
        sourceRegistry = mock(BankSourceRegistry.class);
        transactionQueries = mock(TransactionQueryService.class);
        cleanupTask = new AccountSourceCleanupTask(accountCommands, sourceRegistry, transactionQueries);
    }

    @Test
    void cleanupFailureRemainsPendingAndScheduledRetryCompletesTask() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID cleanupId = UUID.randomUUID();
        AccountSourceCleanupRequested cleanup =
                new AccountSourceCleanupRequested(cleanupId, userId, accountId);

        when(accountCommands.findPendingSourceCleanup(cleanupId)).thenReturn(Optional.of(cleanup));
        when(accountCommands.findPendingSourceCleanups(50)).thenReturn(List.of(cleanup));
        doThrow(new IllegalStateException("Mongo temporarily down"))
                .doNothing()
                .when(sourceRegistry)
                .purgeByAccountId(userId, accountId, Set.of());

        cleanupTask.handleCleanupRequested(cleanup);
        verify(accountCommands, never()).markSourceCleanupCompleted(any(), any());

        cleanupTask.runCleanupRetries();

        verify(accountCommands).markSourceCleanupCompleted(eq(cleanupId), any(OffsetDateTime.class));
    }

    @Test
    void retainedCounterpartSourceDocumentsAreExcludedFromCleanup() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID cleanupId = UUID.randomUUID();
        var cleanup = new AccountSourceCleanupRequested(cleanupId, userId, accountId);
        when(accountCommands.findPendingSourceCleanup(cleanupId)).thenReturn(Optional.of(cleanup));
        when(transactionQueries.findReferencedSourceDocumentRefs(userId))
                .thenReturn(Set.of("source-still-used-by-B"));
        cleanupTask.handleCleanupRequested(cleanup);
        verify(sourceRegistry)
                .purgeByAccountId(userId, accountId, Set.of("source-still-used-by-B"));
    }
}
