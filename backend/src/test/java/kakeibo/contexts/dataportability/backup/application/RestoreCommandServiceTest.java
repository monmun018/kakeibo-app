package kakeibo.contexts.dataportability.backup.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreCommitResult;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestorePreviewResult;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreSourceCleanupRequested;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.contexts.dataportability.backup.infrastructure.BackupRestoreExecutor;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import tools.jackson.databind.ObjectMapper;

class RestoreCommandServiceTest {

    private RestoreSessionRepository restoreSessions;
    private ExportFileStorage fileStorage;
    private JsonBackupReader backupReader;
    private BackupRestoreExecutor restoreExecutor;
    private ObjectMapper objectMapper;
    private RestoreCommandService commandService;
    private ApplicationEventPublisher eventPublisher;
    private BankSourceRegistry sourceRegistry;

    @BeforeEach
    void setUp() {
        restoreSessions = mock(RestoreSessionRepository.class);
        fileStorage = mock(ExportFileStorage.class);
        backupReader = mock(JsonBackupReader.class);
        restoreExecutor = mock(BackupRestoreExecutor.class);
        objectMapper = new ObjectMapper();
        eventPublisher = mock(ApplicationEventPublisher.class);
        sourceRegistry = mock(BankSourceRegistry.class);

        commandService =
                new RestoreCommandService(
                        restoreSessions,
                        fileStorage,
                        backupReader,
                        restoreExecutor,
                        objectMapper,
                        eventPublisher,
                        sourceRegistry);
    }

    @Test
    @DisplayName("Should validate archive and persist restore session during upload")
    void shouldUploadAndPreview() throws Exception {
        UUID userId = UUID.randomUUID();
        BackupManifest manifest =
                new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 2, 3, 10, 1, "sha");
        ParsedBackupArchive archive =
                new ParsedBackupArchive(manifest, List.of(), List.of(), List.of(), List.of());

        when(backupReader.read(any())).thenReturn(archive);
        when(fileStorage.resolvePath(any(), any())).thenReturn(Path.of("/tmp/backup.zip"));
        when(fileStorage.openOutputStream(any())).thenReturn(new ByteArrayOutputStream());

        RestorePreviewResult preview =
                commandService.uploadAndPreview(userId, "backup.zip", new byte[] {1, 2, 3});

        assertThat(preview.accountCount()).isEqualTo(2);
        assertThat(preview.categoryCount()).isEqualTo(3);
        assertThat(preview.transactionCount()).isEqualTo(10);
        assertThat(preview.budgetCount()).isEqualTo(1);
        verify(restoreSessions).save(any());
    }

    @Test
    @DisplayName("Should delegate CLEAN_RESTORE to BackupRestoreExecutor and transition status")
    void shouldExecuteCleanRestore() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 1, 1, 1, "sha"),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of());

        RestoreSession session =
                new RestoreSession(
                        sessionId,
                        userId,
                        null,
                        RestoreStatus.VALIDATED,
                        "{}",
                        "{}",
                        "/tmp/sessions/backup.zip",
                        null,
                        OffsetDateTime.now(),
                        null,
                        OffsetDateTime.now().plusHours(24));

        when(restoreSessions.findByIdAndUserId(sessionId, userId)).thenReturn(Optional.of(session));
        when(fileStorage.openInputStream("/tmp/sessions/backup.zip"))
                .thenReturn(new ByteArrayInputStream(new byte[] {}));
        when(backupReader.read(any())).thenReturn(archive);
        when(restoreExecutor.executeCleanRestore(userId, archive))
                .thenReturn(new RestoreCommitResult(1, 1, 1, 1));
        String staleVersion = "1785542400000|COMMITTED";
        when(sourceRegistry.findSourceDocumentVersionsByUserId(userId))
                .thenReturn(Map.of("stale-doc", staleVersion));

        RestoreCommitResult result =
                commandService.commitRestore(userId, sessionId, RestoreStrategy.CLEAN_RESTORE);

        assertThat(result.accountsRestored()).isEqualTo(1);
        assertThat(result.categoriesRestored()).isEqualTo(1);
        assertThat(result.transactionsRestored()).isEqualTo(1);
        assertThat(result.budgetsRestored()).isEqualTo(1);

        verify(restoreExecutor).executeCleanRestore(userId, archive);
        InOrder order = inOrder(restoreSessions);
        order.verify(restoreSessions).lockUserForRestore(userId);
        order.verify(restoreSessions).findByIdAndUserId(sessionId, userId);
        ArgumentCaptor<RestoreSession> sessionCaptor = ArgumentCaptor.forClass(RestoreSession.class);
        verify(restoreSessions).save(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().status()).isEqualTo(RestoreStatus.CLEANUP_PENDING);
        assertThat(sessionCaptor.getValue().strategy()).isEqualTo(RestoreStrategy.CLEAN_RESTORE);
        assertThat(sessionCaptor.getValue().completedAt()).isNull();
        assertThat(sessionCaptor.getValue().cleanupSourceDocumentVersions())
                .containsExactlyEntriesOf(Map.of("stale-doc", staleVersion));
        verify(eventPublisher).publishEvent(new RestoreSourceCleanupRequested(sessionId));
    }

    @Test
    @DisplayName("Should delegate MERGE to BackupRestoreExecutor and transition status")
    void shouldExecuteMergeRestore() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("1.0", "2026.08", OffsetDateTime.now(), userId, 1, 0, 0, 0, "sha"),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of());

        RestoreSession session =
                new RestoreSession(
                        sessionId,
                        userId,
                        null,
                        RestoreStatus.VALIDATED,
                        "{}",
                        "{}",
                        "/tmp/sessions/backup.zip",
                        null,
                        OffsetDateTime.now(),
                        null,
                        OffsetDateTime.now().plusHours(24));

        when(restoreSessions.findByIdAndUserId(sessionId, userId)).thenReturn(Optional.of(session));
        when(fileStorage.openInputStream("/tmp/sessions/backup.zip"))
                .thenReturn(new ByteArrayInputStream(new byte[] {}));
        when(backupReader.read(any())).thenReturn(archive);
        when(restoreExecutor.executeMergeRestore(userId, archive))
                .thenReturn(new RestoreCommitResult(0, 0, 0, 0));

        RestoreCommitResult result =
                commandService.commitRestore(userId, sessionId, RestoreStrategy.MERGE);

        assertThat(result.accountsRestored()).isEqualTo(0);
        verify(restoreExecutor).executeMergeRestore(userId, archive);
        verify(restoreSessions).save(any());
    }

    @Test
    @DisplayName("Should reject uploadAndPreview when archive has missing account reference")
    void shouldRejectInvalidAccountReferenceDuringUpload() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID missingAccountId = UUID.randomUUID();
        TransactionSnapshot orphanTxn =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(500),
                        "JPY",
                        LocalDate.of(2026, 8, 5),
                        missingAccountId,
                        null,
                        null,
                        null,
                        "Orphan",
                        "posted",
                        null,
                        null);
        ParsedBackupArchive invalidArchive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 0, 0, 1, 0, "sha"),
                        List.of(),
                        List.of(),
                        List.of(orphanTxn),
                        List.of());

        when(backupReader.read(any())).thenReturn(invalidArchive);

        assertThatThrownBy(() -> commandService.uploadAndPreview(userId, "bad.zip", new byte[] {1}))
                .isInstanceOf(RestoreInvalidArchiveException.class)
                .satisfies(
                        ex -> {
                            RestoreInvalidArchiveException err = (RestoreInvalidArchiveException) ex;
                            assertThat(err.errorCode())
                                    .isEqualTo(RestoreInvalidArchiveException.CODE_INVALID_ACCOUNT_REFERENCE);
                            assertThat(err.errorCount()).isEqualTo(1);
                        });

        verify(restoreSessions, never()).save(any());
        verify(fileStorage, never()).openOutputStream(any());
    }

    @Test
    @DisplayName(
            "Should reject stale VALIDATED session with invalid account references before Mongo read or DB purge")
    void shouldRejectStaleValidatedSessionBeforeMongoOrExecutor() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID missingAccountId = UUID.randomUUID();

        TransactionSnapshot orphanTxn =
                new TransactionSnapshot(
                        UUID.randomUUID(),
                        "expense",
                        BigDecimal.valueOf(500),
                        "JPY",
                        LocalDate.of(2026, 8, 5),
                        missingAccountId,
                        null,
                        null,
                        null,
                        "Orphan",
                        "posted",
                        null,
                        null);
        ParsedBackupArchive invalidArchive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 0, 0, 1, 0, "sha"),
                        List.of(),
                        List.of(),
                        List.of(orphanTxn),
                        List.of());

        RestoreSession staleSession =
                new RestoreSession(
                        sessionId,
                        userId,
                        null,
                        RestoreStatus.VALIDATED,
                        "{}",
                        "{}",
                        "/tmp/sessions/bad.zip",
                        null,
                        OffsetDateTime.now(),
                        null,
                        OffsetDateTime.now().plusHours(24));

        when(restoreSessions.findByIdAndUserId(sessionId, userId))
                .thenReturn(Optional.of(staleSession));
        when(fileStorage.openInputStream("/tmp/sessions/bad.zip"))
                .thenReturn(new ByteArrayInputStream(new byte[] {}));
        when(backupReader.read(any())).thenReturn(invalidArchive);

        assertThatThrownBy(
                        () -> commandService.commitRestore(userId, sessionId, RestoreStrategy.CLEAN_RESTORE))
                .isInstanceOf(RestoreInvalidArchiveException.class);

        verify(sourceRegistry, never()).findSourceDocumentVersionsByUserId(any());
        verify(restoreExecutor, never()).executeCleanRestore(any(), any());
        verify(restoreExecutor, never()).executeMergeRestore(any(), any());
        verify(restoreSessions, never()).save(any());
    }

    @Test
    @DisplayName("Should throw RestoreTargetConflictException when another session is CLEANUP_PENDING")
    void shouldThrowConflictWhenCleanupPending() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        ParsedBackupArchive archive =
                new ParsedBackupArchive(
                        new BackupManifest("2.0", "2026.09", OffsetDateTime.now(), userId, 1, 0, 0, 0, "sha"),
                        List.of(
                                new kakeibo.contexts.dataportability.backup.infrastructure
                                        .JsonBackupWriter.AccountSnapshot(
                                        accountId,
                                        "Wallet",
                                        "cash",
                                        "JPY",
                                        null,
                                        null,
                                        BigDecimal.ZERO,
                                        null,
                                        BigDecimal.ZERO,
                                        null,
                                        null)),
                        List.of(),
                        List.of(),
                        List.of());

        RestoreSession session =
                new RestoreSession(
                        sessionId,
                        userId,
                        null,
                        RestoreStatus.VALIDATED,
                        "{}",
                        "{}",
                        "/tmp/sessions/old.zip",
                        null,
                        OffsetDateTime.now(),
                        null,
                        OffsetDateTime.now().plusHours(24));

        when(restoreSessions.findByIdAndUserId(sessionId, userId)).thenReturn(Optional.of(session));
        when(fileStorage.openInputStream("/tmp/sessions/old.zip"))
                .thenReturn(new ByteArrayInputStream(new byte[] {}));
        when(backupReader.read(any())).thenReturn(archive);
        when(restoreSessions.existsCleanupPendingByUserId(userId)).thenReturn(true);

        assertThatThrownBy(
                        () -> commandService.commitRestore(userId, sessionId, RestoreStrategy.CLEAN_RESTORE))
                .isInstanceOf(RestoreTargetConflictException.class)
                .satisfies(
                        ex ->
                                assertThat(((RestoreTargetConflictException) ex).errorCode())
                                        .isEqualTo(RestoreTargetConflictException.CODE_CLEANUP_PENDING));
    }
}
