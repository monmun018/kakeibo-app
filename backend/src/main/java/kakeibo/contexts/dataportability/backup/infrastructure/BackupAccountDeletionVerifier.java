package kakeibo.contexts.dataportability.backup.infrastructure;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.DeletionSnapshot;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupWriter.TransactionSnapshot;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.ledger.account.application.AccountDeletionBackupVerifier;
import kakeibo.sharedkernel.application.ConflictException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Checks the actual saved backup payload before allowing destructive account deletion. */
@Component
public class BackupAccountDeletionVerifier implements AccountDeletionBackupVerifier {
    private final ExportJobRepository jobs;
    private final ExportFileStorage storage;
    private final JsonBackupReader reader;
    private final JsonBackupWriter writer;
    private final ObjectMapper json;

    /** Uses existing export storage and schema readers rather than trusting client backup flags. */
    public BackupAccountDeletionVerifier(
            ExportJobRepository jobs,
            ExportFileStorage storage,
            JsonBackupReader reader,
            JsonBackupWriter writer,
            ObjectMapper json) {
        this.jobs = jobs;
        this.storage = storage;
        this.reader = reader;
        this.writer = writer;
        this.json = json;
    }

    /** {@inheritDoc} */
    @Override
    public void requireUsableBackup(UUID userId, UUID accountId, UUID jobId, OffsetDateTime now) {
        // Step 1: Verify ownership, completion, format, scope and lifetime before reading any file.
        var job =
                jobs.findByIdAndUserId(jobId, userId)
                        .orElseThrow(
                                () ->
                                        new ConflictException("BACKUP_UNAVAILABLE: Create and download a new backup"));
        if (job.exportType() != ExportType.BACKUP
                || job.format() != ExportFormat.JSON_ZIP
                || job.scope() != ExportScope.ALL
                || job.status() != ExportStatus.COMPLETED
                || job.completedAt() == null
                || !job.expiresAt().isAfter(now)
                || job.filePath() == null) {
            throw new ConflictException("BACKUP_UNAVAILABLE: Create and download a new backup");
        }
        // Step 2: Compare the saved payload, not creation/completion timestamps, with current facts.
        try (var input = storage.openInputStream(job.filePath())) {
            var archive = reader.read(input);
            if (!userId.equals(archive.manifest().userId())) {
                throw new ConflictException("BACKUP_UNAVAILABLE: Backup owner does not match");
            }
            var savedAccount =
                    archive.accounts().stream()
                            .filter(a -> accountId.equals(a.id()))
                            .findFirst()
                            .orElseThrow(
                                    () -> new ConflictException("BACKUP_STALE: Wallet is missing from backup"));
            var savedTransactions =
                    archive.transactions().stream()
                            .filter(t -> accountId.equals(t.accountId()) || accountId.equals(t.toAccountId()))
                            .sorted(Comparator.comparing(TransactionSnapshot::id))
                            .toList();
            var savedSnapshot = new DeletionSnapshot(savedAccount, savedTransactions);
            var currentSnapshot = writer.deletionSnapshot(userId, accountId);
            var savedTree = json.valueToTree(savedSnapshot);
            var currentTree = json.valueToTree(currentSnapshot);
            if (!savedTree.equals(currentTree)) {
                throw new ConflictException(
                        "BACKUP_STALE: Wallet data changed; create and download a new backup");
            }
        } catch (IOException | IllegalArgumentException | tools.jackson.core.JacksonException ex) {
            throw new ConflictException(
                    "BACKUP_UNAVAILABLE: Cannot read a valid backup; create a new one");
        }
    }
}
