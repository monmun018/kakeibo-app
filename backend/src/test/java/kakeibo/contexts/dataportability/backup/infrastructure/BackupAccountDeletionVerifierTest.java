package kakeibo.contexts.dataportability.backup.infrastructure;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.AccountSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.DeletionSnapshot;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.sharedkernel.application.ConflictException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class BackupAccountDeletionVerifierTest {
    private final UUID userId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final UUID jobId = UUID.randomUUID();
    private final OffsetDateTime now = OffsetDateTime.parse("2026-09-06T00:00:00Z");
    private final ExportJobRepository jobs = mock(ExportJobRepository.class);
    private final ExportFileStorage storage = mock(ExportFileStorage.class);
    private final JsonBackupReader reader = mock(JsonBackupReader.class);
    private final JsonBackupWriter writer = mock(JsonBackupWriter.class);
    private final BackupAccountDeletionVerifier verifier =
            new BackupAccountDeletionVerifier(
                    jobs, storage, reader, writer, JsonMapper.builder().build());

    private ExportJob job(ExportStatus status, OffsetDateTime expiresAt) {
        return new ExportJob(
                jobId,
                userId,
                ExportType.BACKUP,
                ExportFormat.JSON_ZIP,
                ExportScope.ALL,
                "{}",
                status,
                "backup.zip",
                123L,
                1,
                null,
                now.minusMinutes(2),
                now.minusMinutes(1),
                expiresAt,
                now.minusMinutes(3));
    }

    private AccountSnapshot account(String name) {
        return new AccountSnapshot(
                accountId,
                name,
                "cash",
                "JPY",
                null,
                null,
                BigDecimal.ZERO,
                null,
                BigDecimal.ZERO,
                now,
                now);
    }

    @Test
    void rejectsMissingOrForeignJobBeforeAccessingAnyFile() {
        when(jobs.findByIdAndUserId(jobId, userId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> verifier.requireUsableBackup(userId, accountId, jobId, now))
                .isInstanceOf(ConflictException.class);
        verifyNoInteractions(storage, reader, writer);
    }

    @Test
    void rejectsFailedAndExpiredJobs() {
        for (var job :
                List.of(job(ExportStatus.FAILED, now.plusHours(1)), job(ExportStatus.COMPLETED, now))) {
            when(jobs.findByIdAndUserId(jobId, userId)).thenReturn(Optional.of(job));
            assertThatThrownBy(() -> verifier.requireUsableBackup(userId, accountId, jobId, now))
                    .isInstanceOf(ConflictException.class);
        }
        verifyNoInteractions(storage, reader, writer);
    }

    @Test
    void verifiesActualWalletSnapshotAndRejectsSubsequentChanges() throws Exception {
        when(jobs.findByIdAndUserId(jobId, userId))
                .thenReturn(Optional.of(job(ExportStatus.COMPLETED, now.plusHours(1))));
        when(storage.openInputStream("backup.zip"))
                .thenAnswer(inv -> new ByteArrayInputStream(new byte[0]));
        var saved = account("Wallet");
        when(reader.read(any()))
                .thenReturn(
                        new ParsedBackupArchive(
                                new BackupManifest("2.0", "test", now, userId, 1, 0, 0, 0, "checksum"),
                                List.of(saved),
                                List.of(),
                                List.of(),
                                List.of()));
        when(writer.deletionSnapshot(userId, accountId))
                .thenReturn(new DeletionSnapshot(saved, List.of()));
        verifier.requireUsableBackup(userId, accountId, jobId, now);
        when(writer.deletionSnapshot(userId, accountId))
                .thenReturn(new DeletionSnapshot(account("Renamed"), List.of()));
        assertThatThrownBy(() -> verifier.requireUsableBackup(userId, accountId, jobId, now))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("BACKUP_STALE");
    }
}
