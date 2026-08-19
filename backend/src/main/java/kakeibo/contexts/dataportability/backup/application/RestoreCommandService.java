package kakeibo.contexts.dataportability.backup.application;

import com.github.f4b6a3.uuid.UuidCreator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.contexts.dataportability.backup.infrastructure.BackupRestoreExecutor;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Application service orchestrating backup ZIP upload, validation, and database restoration. */
@Service
public class RestoreCommandService {

  private static final int DEFAULT_TTL_HOURS = 24;

  private final RestoreSessionRepository restoreSessions;
  private final ExportFileStorage fileStorage;
  private final JsonBackupReader backupReader;
  private final BackupRestoreExecutor restoreExecutor;
  private final ObjectMapper objectMapper;

  /** Constructs the restore command service. */
  public RestoreCommandService(
      RestoreSessionRepository restoreSessions,
      ExportFileStorage fileStorage,
      JsonBackupReader backupReader,
      BackupRestoreExecutor restoreExecutor,
      ObjectMapper objectMapper) {
    this.restoreSessions = restoreSessions;
    this.fileStorage = fileStorage;
    this.backupReader = backupReader;
    this.restoreExecutor = restoreExecutor;
    this.objectMapper = objectMapper;
  }

  /**
   * Uploads and validates a backup ZIP archive, persisting it temporarily for review.
   *
   * @param userId the user performing the restore
   * @param filename the uploaded file name
   * @param zipBytes the binary content of the ZIP archive
   * @return preview information extracted from the archive manifest
   */
  @Transactional
  public RestorePreviewResult uploadAndPreview(UUID userId, String filename, byte[] zipBytes) {
    if (zipBytes == null || zipBytes.length == 0) {
      throw new IllegalArgumentException("Backup archive content cannot be empty");
    }

    UUID sessionId = UuidCreator.getTimeOrderedEpoch();
    OffsetDateTime now = OffsetDateTime.now();
    OffsetDateTime expiresAt = now.plusHours(DEFAULT_TTL_HOURS);

    // Step 1: Validate ZIP integrity and extract manifest & entity counts
    ParsedBackupArchive archive;
    try (ByteArrayInputStream bais = new ByteArrayInputStream(zipBytes)) {
      archive = backupReader.read(bais);
    } catch (Exception ex) {
      throw new IllegalArgumentException("Invalid backup archive: " + ex.getMessage(), ex);
    }

    // Step 2: Persist raw ZIP payload to storage for subsequent commit
    Path rawPath = fileStorage.resolvePath(sessionId, "backup.zip");
    try (OutputStream os = fileStorage.openOutputStream(rawPath)) {
      os.write(zipBytes);
    } catch (IOException ex) {
      throw new IllegalStateException("Failed to persist backup payload file", ex);
    }

    // Step 3: Serialize manifest and preview JSON
    String manifestJson = serializeJson(archive.manifest());
    String previewJson =
        serializeJson(
            new RestorePreviewResult(
                sessionId,
                archive.manifest().schemaVersion(),
                archive.manifest().appVersion(),
                archive.manifest().exportedAt(),
                archive.manifest().accountCount(),
                archive.manifest().categoryCount(),
                archive.manifest().transactionCount(),
                archive.manifest().budgetCount(),
                archive.manifest().checksumSha256()));

    // Step 4: Create and persist restore session
    RestoreSession session =
        new RestoreSession(
            sessionId,
            userId,
            null,
            RestoreStatus.VALIDATED,
            manifestJson,
            previewJson,
            rawPath.toString(),
            null,
            now,
            null,
            expiresAt);
    restoreSessions.save(session);

    return new RestorePreviewResult(
        sessionId,
        archive.manifest().schemaVersion(),
        archive.manifest().appVersion(),
        archive.manifest().exportedAt(),
        archive.manifest().accountCount(),
        archive.manifest().categoryCount(),
        archive.manifest().transactionCount(),
        archive.manifest().budgetCount(),
        archive.manifest().checksumSha256());
  }

  /**
   * Executes the restore commitment using the selected strategy (CLEAN_RESTORE or MERGE).
   *
   * @param userId the user executing the restore
   * @param sessionId the validated restore session ID
   * @param strategy the restoration strategy to apply
   * @return execution outcome counters
   */
  @Transactional
  public RestoreCommitResult commitRestore(UUID userId, UUID sessionId, RestoreStrategy strategy) {
    if (strategy == null) {
      throw new IllegalArgumentException("Restore strategy is required");
    }

    RestoreSession session =
        restoreSessions
            .findByIdAndUserId(sessionId, userId)
            .orElseThrow(
                () -> new IllegalArgumentException("Restore session not found: " + sessionId));

    if (session.status() != RestoreStatus.VALIDATED) {
      throw new IllegalStateException(
          "Restore session is not in VALIDATED state. Current: " + session.status());
    }

    if (session.filePath() == null) {
      throw new IllegalStateException("Restore payload file is missing for session: " + sessionId);
    }

    // Step 1: Open stored ZIP file and parse archive
    ParsedBackupArchive archive;
    try (InputStream is = fileStorage.openInputStream(session.filePath())) {
      archive = backupReader.read(is);
    } catch (Exception ex) {
      session = session.markFailed(ex.getMessage(), OffsetDateTime.now());
      restoreSessions.save(session);
      throw new IllegalStateException("Failed to read backup archive: " + ex.getMessage(), ex);
    }

    // Step 2: Execute restoration strategy via infrastructure executor
    RestoreCommitResult result;
    if (strategy == RestoreStrategy.CLEAN_RESTORE) {
      result = restoreExecutor.executeCleanRestore(userId, archive);
    } else {
      result = restoreExecutor.executeMergeRestore(userId, archive);
    }

    // Step 3: Transition session status to COMMITTED
    RestoreSession updated = session.markCommitted(strategy, OffsetDateTime.now());
    restoreSessions.save(updated);

    return result;
  }

  private String serializeJson(Object obj) {
    try {
      return objectMapper.writeValueAsString(obj);
    } catch (Exception ex) {
      return "{}";
    }
  }

  /** Carries validated backup archive metadata for UI preview. */
  public record RestorePreviewResult(
      UUID sessionId,
      String schemaVersion,
      String appVersion,
      OffsetDateTime exportedAt,
      int accountCount,
      int categoryCount,
      int transactionCount,
      int budgetCount,
      String checksumSha256) {}

  /** Carries counts of records restored during commit. */
  public record RestoreCommitResult(
      int accountsRestored,
      int categoriesRestored,
      int transactionsRestored,
      int budgetsRestored) {}
}
