package kakeibo.contexts.dataportability.backup.application;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.contexts.dataportability.backup.infrastructure.BackupRestoreExecutor;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader;
import kakeibo.contexts.dataportability.backup.infrastructure.JsonBackupReader.ParsedBackupArchive;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.imports.application.port.BankSourceRegistry;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.security.ReauthAction;
import kakeibo.platform.security.ReauthVerifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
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
    private final ApplicationEventPublisher eventPublisher;
    private final BankSourceRegistry sourceRegistry;
    private final BackupArchiveReferenceValidator archiveValidator;
    private final ReauthVerifier reauthVerifier;

    /** Constructs the restore command service with the default archive reference validator. */
    public RestoreCommandService(
            RestoreSessionRepository restoreSessions,
            ExportFileStorage fileStorage,
            JsonBackupReader backupReader,
            BackupRestoreExecutor restoreExecutor,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher,
            BankSourceRegistry sourceRegistry) {
        this(
                restoreSessions,
                fileStorage,
                backupReader,
                restoreExecutor,
                objectMapper,
                eventPublisher,
                sourceRegistry,
                new BackupArchiveReferenceValidator(),
                null);
    }

    /** Constructs the restore command service for tests specifying an archive validator. */
    public RestoreCommandService(
            RestoreSessionRepository restoreSessions,
            ExportFileStorage fileStorage,
            JsonBackupReader backupReader,
            BackupRestoreExecutor restoreExecutor,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher,
            BankSourceRegistry sourceRegistry,
            BackupArchiveReferenceValidator archiveValidator) {
        this(
                restoreSessions,
                fileStorage,
                backupReader,
                restoreExecutor,
                objectMapper,
                eventPublisher,
                sourceRegistry,
                archiveValidator,
                null);
    }

    /** Constructs the production restore command service with step-up re-authentication enforcement. */
    @Autowired
    public RestoreCommandService(
            RestoreSessionRepository restoreSessions,
            ExportFileStorage fileStorage,
            JsonBackupReader backupReader,
            BackupRestoreExecutor restoreExecutor,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher,
            BankSourceRegistry sourceRegistry,
            BackupArchiveReferenceValidator archiveValidator,
            ReauthVerifier reauthVerifier) {
        this.restoreSessions = restoreSessions;
        this.fileStorage = fileStorage;
        this.backupReader = backupReader;
        this.restoreExecutor = restoreExecutor;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
        this.sourceRegistry = sourceRegistry;
        this.archiveValidator =
                archiveValidator != null ? archiveValidator : new BackupArchiveReferenceValidator();
        this.reauthVerifier = reauthVerifier;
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

        UUID sessionId = UuidGenerator.nextUuid();
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusHours(DEFAULT_TTL_HOURS);

        // Step 1: Validate ZIP integrity, extract manifest & entity counts, and validate references
        ParsedBackupArchive archive;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(zipBytes)) {
            archive = backupReader.read(bais);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid backup archive: " + ex.getMessage(), ex);
        }
        archiveValidator.validate(archive);

        // Step 2: Persist raw ZIP payload to storage for subsequent commit
        Path rawPath = fileStorage.resolvePath(sessionId, "backup.zip");
        try (OutputStream os = fileStorage.openOutputStream(rawPath)) {
            os.write(zipBytes);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist backup payload file", ex);
        }

        // Step 3: Serialize manifest and preview JSON
        String manifestJson = serializeJsonOrEmptyObject(archive.manifest());
        String previewJson =
                serializeJsonOrEmptyObject(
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

    /** Executes database restoration without re-authentication for unit tests. */
    @Transactional
    public RestoreCommitResult commitRestore(UUID userId, UUID sessionId, RestoreStrategy strategy) {
        return commitRestore(userId, null, sessionId, strategy, null, null);
    }

    /**
     * Executes database restoration for the validated session after consuming a single-use step-up
     * proof under the serialized per-user restore lock.
     */
    @Transactional
    public RestoreCommitResult commitRestore(
            UUID userId,
            UUID familyId,
            UUID sessionId,
            RestoreStrategy strategy,
            String reauthProof,
            String correlationId) {
        if (strategy == null) {
            throw new IllegalArgumentException("Restore strategy is required");
        }

        // Step 0: Serialize concurrent restore commits for this user before reading session state
        restoreSessions.lockUserForRestore(userId);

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

        if (reauthVerifier != null) {
            reauthVerifier.consumeProofOrRequireReauth(
                    userId,
                    familyId,
                    reauthProof,
                    ReauthAction.COMMIT_RESTORE,
                    "restore:" + sessionId + ":" + strategy.name(),
                    correlationId);
        }

        // Step 1: Open stored ZIP file, parse archive, and validate references before purge or Mongo read
        ParsedBackupArchive archive;
        try (InputStream is = fileStorage.openInputStream(session.filePath())) {
            archive = backupReader.read(is);
        } catch (Exception ex) {
            session = session.markFailed(ex.getMessage(), OffsetDateTime.now());
            restoreSessions.save(session);
            throw new IllegalStateException("Failed to read backup archive: " + ex.getMessage(), ex);
        }
        archiveValidator.validate(archive);

        // Step 2: Snapshot exact Mongo document versions that predate a clean restore.
        Map<String, String> cleanupSourceDocumentVersions =
                strategy == RestoreStrategy.CLEAN_RESTORE
                        ? snapshotCleanupSourceDocumentVersions(userId, archive)
                        : Map.of();

        // Step 3: Execute restoration strategy via infrastructure executor
        RestoreCommitResult result;
        if (strategy == RestoreStrategy.CLEAN_RESTORE) {
            result = restoreExecutor.executeCleanRestore(userId, archive);
        } else {
            result = restoreExecutor.executeMergeRestore(userId, archive);
        }

        // Step 4: Clean restores retain their archive until Mongo cleanup succeeds. Publishing inside
        // the transaction lets the listener run only after PostgreSQL commits; the persisted pending
        // state also lets the scheduled retry recover from process or Mongo failures.
        RestoreSession updated =
                strategy == RestoreStrategy.CLEAN_RESTORE
                        ? session.markCleanupPending(strategy, cleanupSourceDocumentVersions)
                        : session.markCommitted(strategy, OffsetDateTime.now());
        restoreSessions.save(updated);
        if (strategy == RestoreStrategy.CLEAN_RESTORE) {
            eventPublisher.publishEvent(new RestoreSourceCleanupRequested(sessionId));
        }

        return result;
    }

    /**
     * Captures existing source-document versions that are absent from the restored archive so
     * post-commit cleanup removes only stale imports without racing concurrent clean restores.
     */
    private Map<String, String> snapshotCleanupSourceDocumentVersions(
            UUID userId, ParsedBackupArchive archive) {
        if (restoreSessions.existsCleanupPendingByUserId(userId)) {
            throw new RestoreTargetConflictException(
                    RestoreTargetConflictException.CODE_CLEANUP_PENDING,
                    "Previous clean restore cleanup is still in progress",
                    Map.of());
        }
        Set<String> preservedSourceDocumentRefs = new HashSet<>();
        archive.transactions().stream()
                .map(transaction -> transaction.source())
                .filter(source -> source != null && source.sourceDocumentRef() != null)
                .forEach(source -> preservedSourceDocumentRefs.add(source.sourceDocumentRef()));
        Map<String, String> existingSourceDocumentVersions =
                sourceRegistry.findSourceDocumentVersionsByUserId(userId);
        Map<String, String> staleSourceDocumentVersions =
                new LinkedHashMap<>(existingSourceDocumentVersions);
        staleSourceDocumentVersions.keySet().removeAll(preservedSourceDocumentRefs);
        return Map.copyOf(staleSourceDocumentVersions);
    }

    /**
     * Serializes preview/manifest metadata to JSON, falling back to {@code "{}"} when serialization
     * fails so staging a restore session remains resilient.
     */
    private String serializeJsonOrEmptyObject(Object obj) {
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

    /** Requests post-commit cleanup of stale immutable source documents for a clean restore. */
    public record RestoreSourceCleanupRequested(UUID sessionId) {}
}
