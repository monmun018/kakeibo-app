package kakeibo.contexts.dataportability.backup.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreSourceCleanupRequested;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RestoreSourceCleanupTaskTest {

    private static final int CLEANUP_RETRY_BATCH_SIZE = 50;

    private RestoreSessionRepository restoreSessions;
    private BankSourceRegistryPort sourceRegistry;
    private RestoreSourceCleanupTask cleanupTask;

    @BeforeEach
    void setUp() {
        restoreSessions = mock(RestoreSessionRepository.class);
        sourceRegistry = mock(BankSourceRegistryPort.class);
        cleanupTask = new RestoreSourceCleanupTask(restoreSessions, sourceRegistry);
    }

    @Test
    void cleanupFailureRemainsPendingAndScheduledRetryCommitsSession() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        Map<String, String> cleanupTargets = Map.of("stale-doc", "1785542400000|COMMITTED");
        RestoreSession session =
                pendingSession(sessionId, userId)
                        .markCleanupPending(RestoreStrategy.CLEAN_RESTORE, cleanupTargets);

        when(restoreSessions.findById(sessionId)).thenReturn(Optional.of(session));
        when(restoreSessions.findCleanupPendingSessions(CLEANUP_RETRY_BATCH_SIZE))
                .thenReturn(List.of(session));
        doThrow(new IllegalStateException("Mongo unavailable"))
                .doNothing()
                .when(sourceRegistry)
                .purgeSourceDocumentVersions(userId, cleanupTargets);

        cleanupTask.handleCleanupRequested(new RestoreSourceCleanupRequested(sessionId));
        verify(restoreSessions, never()).save(any());

        cleanupTask.runCleanupRetries();

        ArgumentCaptor<RestoreSession> saved = ArgumentCaptor.forClass(RestoreSession.class);
        verify(restoreSessions).save(saved.capture());
        assertThat(saved.getValue().status()).isEqualTo(RestoreStatus.COMMITTED);
        assertThat(saved.getValue().completedAt()).isNotNull();
    }

    private RestoreSession pendingSession(UUID sessionId, UUID userId) {
        return new RestoreSession(
                sessionId,
                userId,
                RestoreStrategy.CLEAN_RESTORE,
                RestoreStatus.CLEANUP_PENDING,
                "{}",
                "{}",
                "/tmp/backup.zip",
                null,
                OffsetDateTime.now(),
                null,
                OffsetDateTime.now().minusMinutes(1));
    }
}
