package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.CONFIRM_STARTED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.CONFIRM_SUCCEEDED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.DRAFT_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_EMPTY_FILE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_FILE_METADATA_MISMATCH;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_REQUIRED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_FILE_TYPE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_RETRY_NOT_ALLOWED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_UPLOAD_SESSION_EXPIRED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand.SourceDetails;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.ValidateTransactionCategoryCommand;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Change;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Snapshot;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort.JobQueuedEvent;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrectionRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftItem;
import kakeibo.contexts.receipt.domain.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRevision;
import kakeibo.contexts.receipt.domain.ReceiptDraftRevisionRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.domain.ReceiptEvidenceRepository;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

/** Owns synchronous Receipt mutations from upload registration through ledger confirmation. */
@Service
@RequiredArgsConstructor
public class ReceiptCommandService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptCommandService.class);
    private static final int IDEMPOTENCY_KEY_MAX = 120;

    private final ReceiptSessionRepository receiptSessions;
    private final ReceiptJobRepository receiptJobs;
    private final ReceiptDraftRepository receiptDrafts;
    private final ReceiptDraftCorrectionRepository receiptDraftCorrections;
    private final ReceiptConfirmationRepository receiptConfirmations;
    private final IdentityUserDirectory identityUsers;
    private final TransactionCommands transactionCommands;
    private final MonthlySnapshotCommandService monthlyReports;
    private final ReceiptObjectStoragePort objectStorage;
    private final ReceiptProcessingPolicy configuration;
    private final ReceiptEventOutboxPort eventOutbox;
    private final ReceiptMetricsPort metrics;
    private final ReceiptResultMapper resultMapper;
    private final ReceiptAuditTrail auditTrail;
    private final ReceiptJsonCodec jsonCodec;
    private final JdbcTemplate jdbcTemplate;
    private final ReceiptUserEventCursorService cursorService;
    private final ReceiptEventRepository receiptEventRepo;
    private final ReceiptRepository receiptRepo;
    private final ReceiptDraftRepository redesignedDraftRepo;
    private final ReceiptDraftItemRepository draftItemRepo;
    private final ReceiptDraftRevisionRepository draftRevisionRepo;
    private final ReceiptEvidenceRepository evidenceRepo;
    private final ReceiptAssetRepository assetRepo;
    private final ReceiptRunLeaseManager leaseManager;

    /** Exception thrown when a receipt mutation encounters a conflict. */
    public static class ReceiptConflictException extends RuntimeException {
        public ReceiptConflictException(String message) {
            super(message);
        }

        public ReceiptConflictException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Exception thrown when an idempotency key is reused with a conflicting payload. */
    public static class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException(String message) {
            super(message);
        }
    }

    /** Registers upload intent and returns a short-lived binary upload instruction. */
    @Transactional
    public RegisterUploadResult registerUpload(RegisterUploadCommand command) {
        validateDeclaredFile(command.contentType(), command.sizeBytes());
        identityUsers
                .findUserById(command.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        ReceiptSession session = new ReceiptSession();
        session.setUserId(command.userId());
        session.setReceiptStatus(STATUS_AWAITING_UPLOAD);
        session.setOriginalFileName(trimToNull(command.fileName(), 200));
        session.setOriginalContentType(normalizeContentType(command.contentType()));
        session.setOriginalSizeBytes(command.sizeBytes());
        session.setRetryable(false);
        session.setRegistrationAt(now);
        session.setAwaitingUploadExpiresAt(now.plusMinutes(configuration.awaitingUploadTtlMinutes()));
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session = receiptSessions.save(session);
        return new RegisterUploadResult(
                session.getId(),
                session.getReceiptStatus(),
                new UploadInstructionResult(
                        "POST", "/receipts/" + session.getId() + "/binary", "multipart/form-data"),
                session.getAwaitingUploadExpiresAt());
    }

    /** Stores a registered binary and atomically schedules its first durable processing attempt. */
    @Transactional
    public UploadBinaryResult uploadBinary(UploadBinaryCommand command) {
        ReceiptSession session =
                receiptSessions
                        .findOwnedForUpdate(command.receiptId(), command.userId())
                        .orElseThrow(() -> new NotFoundException("Receipt not found"));
        if (!STATUS_AWAITING_UPLOAD.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (session.getAwaitingUploadExpiresAt() != null
                && !now.isBefore(session.getAwaitingUploadExpiresAt())) {
            throw new ConflictException(ERROR_UPLOAD_SESSION_EXPIRED);
        }
        byte[] bytes = command.bytes();
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException(ERROR_EMPTY_FILE);
        }
        validateDeclaredFile(command.contentType(), bytes.length);
        String actualContentType = sniffContentType(bytes, command.fileName(), command.contentType());
        if (!normalizeFileName(command.fileName())
                        .equals(normalizeFileName(session.getOriginalFileName()))
                || !normalizeContentType(actualContentType)
                        .equals(normalizeContentType(session.getOriginalContentType()))
                || bytes.length != session.getOriginalSizeBytes()) {
            throw new ConflictException(ERROR_FILE_METADATA_MISMATCH);
        }
        String objectKey =
                objectStorage.buildOriginalObjectKey(
                        session.getUserId(), session.getId(), session.getOriginalFileName());
        objectStorage.write(objectKey, bytes);
        session.setObjectKey(objectKey);
        prepareForQueuedProcessing(session, now);
        ReceiptProcessingJob job =
                receiptJobs.save(newQueuedJob(session, nextAttempt(session.getId()), now));
        receiptSessions.save(session);
        appendQueuedEvent(job, session, now);
        return new UploadBinaryResult(
                session.getId(),
                session.getReceiptStatus(),
                session.getProcessingStage(),
                session.getUploadedAt());
    }

    /** Schedules a new attempt only when the receipt and prior jobs permit retry. */
    @Transactional
    public RetryReceiptResult retryReceipt(RetryReceiptCommand command) {
        // Step 1: Query redesigned Receipt aggregate first
        Optional<Receipt> receiptOpt = receiptRepo.findById(command.receiptId());
        if (receiptOpt.isPresent()) {
            Receipt receipt = receiptOpt.get();
            if (!receipt.getOwnerId().equals(command.userId())) {
                throw new NotFoundException("Receipt not found");
            }
            if (receipt.getState() != ReceiptState.FAILED) {
                throw new ConflictException(ERROR_RETRY_NOT_ALLOWED);
            }

            ReceiptRun savedRun = leaseManager.supersedeWithRetryAttempt(receipt.getId());
            String primaryObjectKey =
                    assetRepo.findByReceiptIdOrderByOrdinalAsc(receipt.getId()).stream()
                            .filter(a -> a.getOrdinal() == 1)
                            .findFirst()
                            .map(ReceiptAsset::getObjectKey)
                            .orElse(null);

            eventOutbox.appendJobQueued(
                    new ReceiptEventOutboxPort.JobQueuedEvent(
                            savedRun.getId(),
                            receipt.getId(),
                            receipt.getOwnerId(),
                            primaryObjectKey,
                            savedRun.getAttempt(),
                            OffsetDateTime.now()));

            return new RetryReceiptResult(
                    receipt.getId(),
                    STATUS_PROCESSING,
                    STAGE_QUEUED,
                    savedRun.getId(),
                    savedRun.getAttempt());
        }

        // Step 2: Fall back to legacy session aggregate if present
        ReceiptSession session = null;
        try {
            session =
                    receiptSessions.findOwnedForUpdate(command.receiptId(), command.userId()).orElse(null);
        } catch (Exception ex) {
            log.debug("Legacy receipt_sessions table not available: {}", ex.getMessage());
        }
        if (session == null) {
            throw new NotFoundException("Receipt not found");
        }

        List<ReceiptProcessingJob> activeJobs = receiptJobs.findActive(session.getId());
        if (!activeJobs.isEmpty()) {
            ReceiptProcessingJob active = activeJobs.get(0);
            return new RetryReceiptResult(
                    session.getId(), STATUS_PROCESSING, STAGE_QUEUED, active.getId(), active.getAttemptNo());
        }
        if (!STATUS_FAILED.equals(session.getReceiptStatus())
                || !session.isRetryable()
                || session.getObjectKey() == null) {
            throw new ConflictException(ERROR_RETRY_NOT_ALLOWED);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        prepareForQueuedProcessing(session, now);
        session.setCompletedAt(null);
        ReceiptProcessingJob job =
                receiptJobs.save(newQueuedJob(session, nextAttempt(session.getId()), now));
        receiptSessions.save(session);
        appendQueuedEvent(job, session, now);
        return new RetryReceiptResult(
                session.getId(),
                session.getReceiptStatus(),
                session.getProcessingStage(),
                job.getId(),
                job.getAttemptNo());
    }

    /** Applies user corrections only when the expected optimistic version still matches. */
    @Transactional
    public ReceiptDraftResult updateDraft(UpdateDraftCommand command) {
        ReceiptDraft draft =
                receiptDrafts
                        .findForUpdate(command.draftId(), command.userId())
                        .orElseThrow(() -> new NotFoundException("Draft not found"));
        ReceiptSession session = draft.getReceipt();
        if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        long sourceVersion = versionOf(draft);
        if (command.expectedVersion() == null || sourceVersion != command.expectedVersion()) {
            throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
        }
        Snapshot before = auditTrail.snapshot(draft);
        applyDraftChanges(draft, command);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        draft.setUpdatedAt(now);
        draft = receiptDrafts.saveAndFlush(draft);
        recordCorrections(draft, before, sourceVersion, now);
        session.setMerchantPreview(draft.getMerchantName());
        session.setTotalPreview(draft.getTotal());
        session.setCurrencyPreview(draft.getCurrency());
        session.setUpdatedAt(now);
        receiptSessions.save(session);
        return resultMapper.toDraftResult(draft);
    }

    /** Confirms a locked draft idempotently and records the resulting Ledger transaction. */
    @Transactional
    public ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command) {
        TimerHandle confirmSample = metrics.startTimer();
        ObservationHandle observation = metrics.openConfirmObservation(null, command.draftId());
        observation.start();
        try (ScopeHandle ignored = observation.openScope()) {
            String idempotencyKey = normalizeIdempotencyKey(command.idempotencyKey());
            String requestHash = buildRequestHash(command);
            Optional<ReceiptConfirmRequest> existing =
                    receiptConfirmations.findForUpdate(command.userId(), idempotencyKey);
            ReceiptConfirmResult replay = replay(existing, requestHash);
            if (replay != null) {
                return replay;
            }
            ReceiptDraft draft =
                    receiptDrafts
                            .findForUpdate(command.draftId(), command.userId())
                            .orElseThrow(() -> new NotFoundException("Draft not found"));
            ReceiptSession session = draft.getReceipt();
            observation.addHighCardinality("receipt_id", session.getId().toString());
            if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
                throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
            }
            if (command.expectedDraftVersion() == null
                    || versionOf(draft) != command.expectedDraftVersion()) {
                throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
            }
            ReceiptConfirmRequest request =
                    existing.orElseGet(() -> createConfirmation(command, draft, idempotencyKey, requestHash));
            replay = replay(Optional.of(request), requestHash);
            if (replay != null) {
                return replay;
            }
            if (session.getConfirmedTransactionId() != null) {
                throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
            }
            if (draft.getTotal() == null || draft.getTotal().signum() <= 0) {
                throw new IllegalArgumentException("Draft total must be greater than zero before confirm");
            }
            UUID categoryId = command.categoryId() != null ? command.categoryId() : draft.getCategoryId();
            LocalDate transactionDate =
                    command.txnDateOverride() != null
                            ? command.txnDateOverride()
                            : draft.getPurchasedAt() != null
                                    ? draft.getPurchasedAt()
                                    : LocalDate.now(ZoneOffset.UTC);
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            UUID transactionId =
                    transactionCommands.recordCategorizedImportedTransaction(
                            new RecordCategorizedImportedTransactionCommand(
                                    command.userId(),
                                    command.accountId(),
                                    categoryId,
                                    draft.getTotal().abs(),
                                    transactionDate,
                                    draft.getMerchantName(),
                                    renderNote(command.noteTemplate(), draft),
                                    false,
                                    null,
                                    now,
                                    receiptSource(session, draft, now)));
            session.setReceiptStatus(STATUS_CONFIRMED);
            session.setConfirmedAt(now);
            session.setConfirmedTransactionId(transactionId);
            session.setUpdatedAt(now);
            receiptSessions.save(session);
            draft.setDraftStatus(DRAFT_CONFIRMED);
            draft.setUpdatedAt(now);
            receiptDrafts.save(draft);
            receiptDraftCorrections.updateCorrectionStatus(draft.getId(), "RECORDED", "CONFIRMED", now);
            ReceiptConfirmResult response =
                    new ReceiptConfirmResult(draft.getId(), transactionId, session.getId(), STATUS_CONFIRMED);
            request.setStatus(CONFIRM_SUCCEEDED);
            request.setTransactionId(transactionId);
            request.setResponseJson(jsonCodec.write(response));
            request.setUpdatedAt(now);
            receiptConfirmations.save(request);
            return response;
        } finally {
            metrics.recordConfirmDuration(confirmSample);
            observation.stop();
        }
    }

    /**
     * Transitions an uploaded receipt into the initial processing state while clearing any stale
     * failure details left by an earlier attempt.
     */
    private void prepareForQueuedProcessing(ReceiptSession session, OffsetDateTime now) {
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setProcessingStage(STAGE_QUEUED);
        if (session.getUploadedAt() == null) {
            session.setUploadedAt(now);
        }
        session.setErrorCode(null);
        session.setErrorMessage(null);
        session.setRetryable(false);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);
    }

    /** Creates the persisted job state for a specific processing attempt. */
    private ReceiptProcessingJob newQueuedJob(
            ReceiptSession session, int attemptNo, OffsetDateTime now) {
        ReceiptProcessingJob job = new ReceiptProcessingJob();
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setStage(STAGE_QUEUED);
        job.setAttemptNo(attemptNo);
        job.setStageAttempt(1);
        job.setRetryable(false);
        job.setQueuedAt(now);
        job.setLastHeartbeatAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        return job;
    }

    /** Allocates the next monotonically increasing attempt number for a receipt. */
    private int nextAttempt(UUID receiptId) {
        return receiptJobs.findMaxAttemptNo(receiptId) + 1;
    }

    /** Publishes the durable outbox signal only after the session and job have been prepared. */
    private void appendQueuedEvent(
            ReceiptProcessingJob job, ReceiptSession session, OffsetDateTime now) {
        eventOutbox.appendJobQueued(
                new JobQueuedEvent(
                        job.getId(),
                        session.getId(),
                        session.getUserId(),
                        session.getObjectKey(),
                        job.getAttemptNo(),
                        now));
    }

    /**
     * Applies caller-supplied corrections while preserving omitted values and validating the category
     * through Ledger's command-side contract before it can influence confirmation.
     */
    private void applyDraftChanges(ReceiptDraft draft, UpdateDraftCommand command) {
        if (command.merchantName() != null) {
            draft.setMerchantName(trimToNull(command.merchantName(), 160));
        }
        if (command.purchasedAt() != null) {
            draft.setPurchasedAt(command.purchasedAt());
        }
        if (command.currency() != null && !command.currency().isBlank()) {
            draft.setCurrency(command.currency().trim().toUpperCase(Locale.ROOT));
        }
        if (command.subtotal() != null) {
            draft.setSubtotal(nonNegative("subtotal", command.subtotal()));
        }
        if (command.tax() != null) {
            draft.setTax(nonNegative("tax", command.tax()));
        }
        if (command.total() != null) {
            draft.setTotal(nonNegative("total", command.total()));
        }
        if (command.categoryId() != null) {
            transactionCommands.validateCategory(
                    new ValidateTransactionCategoryCommand(command.userId(), command.categoryId()));
            draft.setCategoryId(command.categoryId());
        }
        if (command.items() != null) {
            draft.setItemsJson(jsonCodec.write(command.items()));
        }
    }

    /** Persists a version-linked audit record only when the draft actually changed. */
    private void recordCorrections(
            ReceiptDraft draft, Snapshot before, long sourceVersion, OffsetDateTime createdAt) {
        List<Change> changes = auditTrail.diff(before, draft);
        if (changes.isEmpty()) {
            return;
        }
        ReceiptDraftCorrection correction = new ReceiptDraftCorrection();
        correction.setDraft(draft);
        correction.setReceipt(draft.getReceipt());
        correction.setUserId(draft.getReceipt().getUserId());
        correction.setSourceVersion(sourceVersion);
        correction.setTargetVersion(versionOf(draft));
        correction.setStatus("RECORDED");
        correction.setCorrectionsJson(jsonCodec.write(changes));
        correction.setCreatedAt(createdAt);
        receiptDraftCorrections.save(correction);
    }

    /**
     * Claims an idempotency key for confirmation, recovering the concurrently created request when
     * the unique constraint wins the race.
     */
    private ReceiptConfirmRequest createConfirmation(
            ConfirmDraftCommand command, ReceiptDraft draft, String idempotencyKey, String requestHash) {
        ReceiptConfirmRequest created = new ReceiptConfirmRequest();
        created.setDraft(draft);
        created.setReceipt(draft.getReceipt());
        created.setUserId(draft.getReceipt().getUserId());
        created.setIdempotencyKey(idempotencyKey);
        created.setRequestHash(requestHash);
        created.setStatus(CONFIRM_STARTED);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        created.setCreatedAt(now);
        created.setUpdatedAt(now);
        try {
            return receiptConfirmations.save(created);
        } catch (DataIntegrityViolationException ex) {
            return receiptConfirmations
                    .findForUpdate(command.userId(), idempotencyKey)
                    .orElseThrow(() -> ex);
        }
    }

    /**
     * Replays a completed confirmation, rejects reuse with different input, and returns {@code null}
     * while an equivalent request is not yet complete.
     */
    private ReceiptConfirmResult replay(Optional<ReceiptConfirmRequest> request, String requestHash) {
        if (request.isEmpty()) {
            return null;
        }
        ReceiptConfirmRequest existing = request.get();
        if (!requestHash.equals(existing.getRequestHash())) {
            throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
        }
        if (!CONFIRM_SUCCEEDED.equals(existing.getStatus()) || existing.getResponseJson() == null) {
            return null;
        }
        return jsonCodec.read(
                existing.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
    }

    /** Maps Receipt-owned provenance into the Ledger command's technology-neutral source facts. */
    private SourceDetails receiptSource(
            ReceiptSession session, ReceiptDraft draft, OffsetDateTime now) {
        return new SourceDetails(
                "receipt",
                "receipt_ocr",
                null,
                session.getId().toString(),
                null,
                null,
                null,
                draft.getId().toString(),
                session.getId() + ":" + draft.getId(),
                null,
                now,
                now);
    }

    /**
     * Rejects empty, oversized, or disallowed uploads before an object-storage write is attempted.
     */
    private void validateDeclaredFile(String contentType, long sizeBytes) {
        if (sizeBytes <= 0) {
            throw new IllegalArgumentException(ERROR_EMPTY_FILE);
        }
        if (sizeBytes > configuration.maxFileSizeBytes()) {
            throw new IllegalArgumentException("FILE_TOO_LARGE");
        }
        String normalized = normalizeContentType(contentType);
        boolean allowed =
                configuration.allowedContentTypes().stream()
                        .map(this::normalizeContentType)
                        .anyMatch(normalized::equals);
        if (!allowed) {
            throw new IllegalArgumentException(ERROR_INVALID_FILE_TYPE);
        }
    }

    /**
     * Resolves the effective media type from content signatures, using the declared type only as a
     * final fallback.
     */
    private String sniffContentType(byte[] bytes, String fileName, String fallback) {
        try {
            String guessed =
                    java.net.URLConnection.guessContentTypeFromStream(new ByteArrayInputStream(bytes));
            if (guessed != null) {
                return guessed;
            }
        } catch (Exception ignored) {
            // Signature detection below remains authoritative for supported receipt formats.
        }
        if (bytes.length >= 4
                && bytes[0] == 0x25
                && bytes[1] == 0x50
                && bytes[2] == 0x44
                && bytes[3] == 0x46) {
            return "application/pdf";
        }
        if (bytes.length >= 4
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return "application/pdf";
        }
        return fallback == null ? "" : fallback;
    }

    /** Produces a stable hash of every confirmation input governed by the idempotency key. */
    private String buildRequestHash(ConfirmDraftCommand command) {
        try {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("accountId", command.accountId());
            values.put("categoryId", command.categoryId());
            values.put("noteTemplate", command.noteTemplate());
            values.put("txnDateOverride", command.txnDateOverride());
            values.put("expectedDraftVersion", command.expectedDraftVersion());
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(jsonCodec.write(values).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot hash request");
        }
    }

    /** Enforces the externally supported idempotency-key presence and length contract. */
    private String normalizeIdempotencyKey(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(ERROR_IDEMPOTENCY_KEY_REQUIRED);
        }
        String normalized = raw.trim();
        if (normalized.length() > IDEMPOTENCY_KEY_MAX) {
            throw new IllegalArgumentException(ERROR_IDEMPOTENCY_KEY_REQUIRED);
        }
        return normalized;
    }

    /** Renders the receipt note without exposing Receipt draft structure to Ledger. */
    private String renderNote(String template, ReceiptDraft draft) {
        String base = template == null || template.isBlank() ? "{merchant} / receipt OCR" : template;
        return base.replace(
                "{merchant}", draft.getMerchantName() == null ? "receipt" : draft.getMerchantName());
    }

    /** Enforces the non-negative monetary invariant for corrected receipt amounts. */
    private BigDecimal nonNegative(String field, BigDecimal value) {
        if (value.signum() < 0) {
            throw new IllegalArgumentException(field + " must be non-negative");
        }
        return value;
    }

    private long versionOf(ReceiptDraft draft) {
        return draft.getVersion() == null ? 0L : draft.getVersion();
    }

    private String normalizeContentType(String contentType) {
        return contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeFileName(String fileName) {
        return fileName == null ? "" : fileName.trim();
    }

    private String trimToNull(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    /** Declares metadata for an upload session before binary transfer begins. */
    public record RegisterUploadCommand(
            UUID userId, String fileName, String contentType, long sizeBytes) {}

    /** Returns the registered receipt identity and upload instruction. */
    public record RegisterUploadResult(
            UUID receiptId,
            String receiptStatus,
            UploadInstructionResult upload,
            OffsetDateTime expiresAt) {}

    /** Transport-neutral instruction describing the binary upload endpoint. */
    public record UploadInstructionResult(String method, String url, String contentType) {}

    /** Carries binary content for a previously registered receipt. */
    public record UploadBinaryCommand(
            UUID userId, UUID receiptId, String fileName, String contentType, byte[] bytes) {}

    /** Reports Receipt state after scheduling the first processing attempt. */
    public record UploadBinaryResult(
            UUID receiptId, String receiptStatus, String processingStage, OffsetDateTime uploadedAt) {}

    /** Identifies an owned failed receipt for retry scheduling. */
    public record RetryReceiptCommand(UUID userId, UUID receiptId) {}

    /** Reports the allocated processing attempt after retry scheduling. */
    public record RetryReceiptResult(
            UUID receiptId, String receiptStatus, String processingStage, UUID jobId, int attemptNo) {}

    /** Replaces supplied editable fields when the expected draft version is current. */
    public record UpdateDraftCommand(
            UUID userId,
            UUID draftId,
            Long expectedVersion,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<DraftItemCommand> items) {}

    /** One normalized line-item replacement supplied by a draft mutation. */
    public record DraftItemCommand(
            String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

    /** Requests idempotent conversion of a reviewed draft into a Ledger transaction. */
    public record ConfirmDraftCommand(
            UUID userId,
            UUID draftId,
            String idempotencyKey,
            Long expectedDraftVersion,
            UUID accountId,
            UUID categoryId,
            String noteTemplate,
            LocalDate txnDateOverride) {}

    /** Identifies the Ledger transaction and final Receipt state produced by confirmation. */
    public record ReceiptConfirmResult(
            UUID draftId, UUID transactionId, UUID receiptId, String receiptStatus) {}

    /**
     * String ownerId overload for confirming a receipt draft into a canonical ledger transaction.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId string representation of the owner's UUID
     * @param command confirmation command parameters
     * @param idempotencyKey client idempotency key
     * @return ledger transaction UUID
     */
    @Transactional
    public UUID confirmReceipt(
            UUID receiptId, String ownerId, ReceiptConfirmCommand command, String idempotencyKey) {
        UUID ownerUuid = UUID.fromString(ownerId);
        return confirmReceipt(receiptId, ownerUuid, null, command, idempotencyKey);
    }

    /**
     * Overload confirming receipt without specifying expected version.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @param command confirmation command parameters
     * @param idempotencyKey client idempotency key
     * @return ledger transaction UUID
     */
    @Transactional
    public UUID confirmReceipt(
            UUID receiptId, UUID ownerId, ReceiptConfirmCommand command, String idempotencyKey) {
        return confirmReceipt(receiptId, ownerId, null, command, idempotencyKey);
    }

    /**
     * Atomically confirms a reviewed receipt draft into a Canonical Ledger transaction with
     * double-checked idempotency locking, version verification, and monotonic event outbox emission.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @param expectedVersion optional expected version of the draft from client
     * @param command confirmation command parameters
     * @param idempotencyKey client idempotency key
     * @return ledger transaction UUID
     */
    @Transactional
    public UUID confirmReceipt(
            UUID receiptId,
            UUID ownerId,
            Long expectedVersion,
            ReceiptConfirmCommand command,
            String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency key is required");
        }

        String requestHash = computeRequestHash(receiptId, command);

        // Step 1: Fast-path idempotency check before acquiring locks
        String fastPathSql =
                """
                SELECT status, command_type, request_hash, stored_response
                FROM receipt_commands
                WHERE owner_id = ? AND idempotency_key = ?
                """;
        List<Map<String, Object>> existingCmds =
                jdbcTemplate.queryForList(fastPathSql, ownerId, idempotencyKey);
        if (!existingCmds.isEmpty()) {
            Map<String, Object> cmd = existingCmds.get(0);
            String existingHash = (String) cmd.get("request_hash");
            if (!requestHash.equals(existingHash)) {
                throw new IdempotencyConflictException(
                        "Idempotency key reused with different request payload: " + idempotencyKey);
            }
            String status = (String) cmd.get("status");
            if ("SUCCEEDED".equals(status)) {
                return extractTransactionId(receiptId, cmd.get("stored_response"));
            }
            throw new ReceiptConflictException(
                    "Confirmation request is already in progress or failed for receipt " + receiptId);
        }

        // Step 2: Acquire pessimistic row locks in uniform order (receipts -> receipt_drafts)
        String lockSql =
                """
                SELECT r.id, r.owner_id, r.state, r.version,
                             d.id AS draft_id, d.version AS draft_version
                FROM receipts r
                JOIN receipt_drafts d ON r.id = d.receipt_id
                WHERE r.id = ?
                FOR UPDATE OF r, d
                """;
        List<Map<String, Object>> lockedRows = jdbcTemplate.queryForList(lockSql, receiptId);
        if (lockedRows.isEmpty()) {
            throw new NotFoundException("Receipt or review draft not found: " + receiptId);
        }
        Map<String, Object> lockedRow = lockedRows.get(0);
        UUID actualOwnerId = (UUID) lockedRow.get("owner_id");
        if (!ownerId.equals(actualOwnerId)) {
            throw new NotFoundException("Receipt or review draft not found: " + receiptId);
        }
        long draftVersion = ((Number) lockedRow.get("draft_version")).longValue();
        if (expectedVersion != null && expectedVersion != draftVersion) {
            throw new ReceiptConflictException(
                    String.format(
                            "Draft version conflict for receipt %s: expected %d but found %d",
                            receiptId, expectedVersion, draftVersion));
        }
        String currentState = (String) lockedRow.get("state");
        long currentVersion = ((Number) lockedRow.get("version")).longValue();
        UUID draftId = (UUID) lockedRow.get("draft_id");

        // Step 3: Double-checked idempotency check under row lock
        List<Map<String, Object>> lockedCmds =
                jdbcTemplate.queryForList(fastPathSql, ownerId, idempotencyKey);
        if (!lockedCmds.isEmpty()) {
            Map<String, Object> cmd = lockedCmds.get(0);
            String existingHash = (String) cmd.get("request_hash");
            if (!requestHash.equals(existingHash)) {
                throw new IdempotencyConflictException(
                        "Idempotency key reused with different request payload: " + idempotencyKey);
            }
            String status = (String) cmd.get("status");
            if ("SUCCEEDED".equals(status)) {
                return extractTransactionId(receiptId, cmd.get("stored_response"));
            }
            throw new ReceiptConflictException(
                    "Confirmation request is already in progress or failed for receipt " + receiptId);
        } else {
            int inserted =
                    jdbcTemplate.update(
                            """
                            INSERT INTO receipt_commands (id, owner_id, idempotency_key, command_type, request_hash, status, created_at, updated_at)
                            VALUES (uuidv7(), ?, ?, 'CONFIRM_RECEIPT', ?, 'STARTED', NOW(), NOW())
                            ON CONFLICT (owner_id, idempotency_key) DO NOTHING
                            """,
                            ownerId,
                            idempotencyKey,
                            requestHash);
            if (inserted == 0) {
                List<Map<String, Object>> raceCmds =
                        jdbcTemplate.queryForList(fastPathSql, ownerId, idempotencyKey);
                if (!raceCmds.isEmpty()) {
                    Map<String, Object> raceCmd = raceCmds.get(0);
                    String raceHash = (String) raceCmd.get("request_hash");
                    if (!requestHash.equals(raceHash)) {
                        throw new IdempotencyConflictException(
                                "Idempotency key reused with different request payload: " + idempotencyKey);
                    }
                    String raceStatus = (String) raceCmd.get("status");
                    if ("SUCCEEDED".equals(raceStatus)) {
                        return extractTransactionId(receiptId, raceCmd.get("stored_response"));
                    }
                }
                throw new ReceiptConflictException(
                        "Concurrent confirmation request in progress with the same idempotency key for receipt "
                                + receiptId);
            }
        }

        // Step 4: Validate receipt is in REVIEW_READY state
        if (!"REVIEW_READY".equals(currentState)) {
            throw new ReceiptConflictException(
                    "Receipt " + receiptId + " is in state " + currentState + ", expected REVIEW_READY");
        }

        // Step 5: Validate business constraints
        if (command.totalAmount() == null || command.totalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Total amount must be greater than zero");
        }
        if (command.totalAmount().scale() > 2) {
            throw new IllegalArgumentException(
                    "Total amount exceeds supported scale of 2 decimal places");
        }
        if (command.receiptDate() == null) {
            throw new IllegalArgumentException("Receipt date is required");
        }
        if (command.accountId() == null) {
            throw new IllegalArgumentException("Account ID is required");
        }
        if (command.categoryId() == null) {
            throw new IllegalArgumentException("Category ID is required");
        }
        if (command.currency() == null || command.currency().isBlank()) {
            throw new IllegalArgumentException("Currency is required");
        }

        String snapshotCurrency = command.currency().trim().toUpperCase(Locale.ROOT);
        if ("JPY".equalsIgnoreCase(snapshotCurrency)
                && command.totalAmount().stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException(
                    "Currency JPY does not support fractional decimal amounts");
        }

        // Step 5b: Validate account ownership and currency compatibility
        List<Map<String, Object>> accountRows =
                jdbcTemplate.queryForList(
                        "SELECT currency FROM accounts WHERE id = ? AND user_id = ?",
                        command.accountId(),
                        ownerId);
        if (accountRows.isEmpty()) {
            throw new NotFoundException("Account not found: " + command.accountId());
        }
        String accountCurrency = (String) accountRows.get(0).get("currency");
        if (!accountCurrency.equalsIgnoreCase(snapshotCurrency)) {
            throw new IllegalArgumentException(
                    String.format(
                            "Currency mismatch between receipt snapshot (%s) and account (%s)",
                            snapshotCurrency, accountCurrency));
        }

        // Step 5c: Validate category ownership
        List<Map<String, Object>> categoryRows =
                jdbcTemplate.queryForList(
                        "SELECT id FROM categories WHERE id = ? AND (user_id = ? OR user_id IS NULL)",
                        command.categoryId(),
                        ownerId);
        if (categoryRows.isEmpty()) {
            throw new NotFoundException("Category not found: " + command.categoryId());
        }

        // Step 6: Post transaction to Canonical Ledger
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        RecordCategorizedImportedTransactionCommand.SourceDetails sourceDetails =
                new RecordCategorizedImportedTransactionCommand.SourceDetails(
                        "receipt",
                        "receipt_ocr",
                        null,
                        receiptId.toString(),
                        null,
                        null,
                        null,
                        draftId.toString(),
                        receiptId + ":" + draftId,
                        null,
                        now,
                        now);

        RecordCategorizedImportedTransactionCommand ledgerCmd =
                new RecordCategorizedImportedTransactionCommand(
                        ownerId,
                        command.accountId(),
                        command.categoryId(),
                        command.totalAmount(),
                        command.receiptDate(),
                        command.merchant(),
                        command.note(),
                        true,
                        "receipt-confirm-" + receiptId,
                        now,
                        sourceDetails);

        UUID transactionId = transactionCommands.recordCategorizedImportedTransaction(ledgerCmd);
        receiptRepo.flush();

        // Step 7: Record receipt_postings
        Map<String, Object> snapshotMap = new LinkedHashMap<>();
        snapshotMap.put("merchant", command.merchant() != null ? command.merchant() : "");
        snapshotMap.put("totalAmount", command.totalAmount().toPlainString());
        snapshotMap.put("currency", snapshotCurrency);
        snapshotMap.put("receiptDate", command.receiptDate().toString());
        snapshotMap.put("accountId", command.accountId().toString());
        snapshotMap.put("categoryId", command.categoryId().toString());
        snapshotMap.put("note", command.note() != null ? command.note() : "");
        String snapshotJson = jsonCodec.write(snapshotMap);

        try {
            jdbcTemplate.update(
                    """
                    INSERT INTO receipt_postings (receipt_id, transaction_id, confirmed_version, confirmed_snapshot, created_at)
                    VALUES (?, ?, ?, ?::jsonb, NOW())
                    """,
                    receiptId,
                    transactionId,
                    draftVersion,
                    snapshotJson);
        } catch (DataIntegrityViolationException ex) {
            throw new ReceiptConflictException(
                    "Receipt posting already exists for receipt " + receiptId, ex);
        }

        // Step 8: Update receipts and receipt_drafts state
        jdbcTemplate.update(
                "UPDATE receipts SET state = 'POSTED', version = version + 1, updated_at = NOW() WHERE id = ?",
                receiptId);

        jdbcTemplate.update(
                """
                UPDATE receipt_drafts
                SET status = 'CONFIRMED',
                        version = version + 1,
                        merchant_name = ?,
                        transaction_date = ?,
                        currency = ?,
                        total_amount = ?,
                        account_id = ?,
                        category_id = ?,
                        note = ?,
                        updated_at = NOW()
                WHERE receipt_id = ?
                """,
                command.merchant(),
                command.receiptDate(),
                snapshotCurrency,
                command.totalAmount(),
                command.accountId(),
                command.categoryId(),
                command.note(),
                receiptId);

        // Step 9: Update receipt_commands with SUCCEEDED status
        Map<String, Object> responseMap = new LinkedHashMap<>();
        responseMap.put("receiptId", receiptId.toString());
        responseMap.put("transactionId", transactionId.toString());
        String responseJson = jsonCodec.write(responseMap);
        jdbcTemplate.update(
                """
                UPDATE receipt_commands
                SET status = 'SUCCEEDED',
                        stored_response = ?::jsonb,
                        updated_at = NOW()
                WHERE owner_id = ? AND idempotency_key = ?
                """,
                responseJson,
                ownerId,
                idempotencyKey);

        // Step 10: Append monotonic outbox event
        long sequence = cursorService.allocateNextSequence(ownerId);
        Map<String, Object> eventMap = new LinkedHashMap<>();
        eventMap.put("receiptId", receiptId.toString());
        eventMap.put("state", "POSTED");
        eventMap.put("transactionId", transactionId.toString());
        eventMap.put("sequence", sequence);
        String eventPayload = jsonCodec.write(eventMap);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        currentVersion + 1,
                        "receipt.posted",
                        eventPayload);
        receiptEventRepo.save(event);

        return transactionId;
    }

    /**
     * Applies debounced autosave patch to a receipt draft with optimistic concurrency verification.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @param expectedVersion optimistic concurrency version expected by client
     * @param patch field patch data
     * @param idempotencyKey client idempotency key
     * @return updated draft entity
     */
    @Transactional
    public ReceiptDraft patchDraft(
            UUID receiptId,
            UUID ownerId,
            long expectedVersion,
            UpdateDraftPatchCommand patch,
            String idempotencyKey) {
        boolean hasIdempotency = idempotencyKey != null && !idempotencyKey.isBlank();
        String requestHash =
                hasIdempotency ? computeRequestHash(receiptId, expectedVersion, patch) : null;

        // Step 1: Fast-path idempotency check before acquiring locks
        if (hasIdempotency) {
            Optional<ReceiptDraft> replayed =
                    findReplayedPatchDraft(receiptId, ownerId, idempotencyKey, requestHash);
            if (replayed.isPresent()) {
                return replayed.get();
            }
        }

        // Step 2: Acquire pessimistic row locks in uniform order (receipts -> receipt_drafts)
        Map<String, Object> lockedRow = acquireAndValidatePatchLock(receiptId, ownerId);

        // Step 3: Double-checked idempotency claim under row lock
        if (hasIdempotency) {
            Optional<ReceiptDraft> replayed =
                    claimPatchIdempotencyUnderLock(receiptId, ownerId, idempotencyKey, requestHash);
            if (replayed.isPresent()) {
                return replayed.get();
            }
        }

        // Step 4: Verify optimistic concurrency draft version and load draft
        long draftVersion = ((Number) lockedRow.get("draft_version")).longValue();
        if (draftVersion != expectedVersion) {
            throw new ReceiptConflictException(
                    String.format(
                            "Draft version conflict for receipt %s: expected %d but found %d",
                            receiptId, expectedVersion, draftVersion));
        }
        UUID draftId = (UUID) lockedRow.get("draft_id");
        ReceiptDraft draft =
                redesignedDraftRepo
                        .findById(draftId)
                        .orElseThrow(() -> new NotFoundException("Draft not found for receipt: " + receiptId));

        // Step 5: Apply patched fields, line items, and save revision + receipt summary
        long nextVersion = expectedVersion + 1;
        applyDraftPatch(draft, patch, nextVersion);
        ReceiptDraft saved =
                persistDraftRevisionAndSummary(draft, ownerId, receiptId, patch, nextVersion);

        // Step 6: Append durable draft.updated event
        appendDraftUpdatedEvent(receiptId, draft.getId(), ownerId, nextVersion);

        // Step 7: Record idempotency success in receipt_commands
        if (hasIdempotency) {
            recordPatchIdempotencySuccess(receiptId, ownerId, idempotencyKey, nextVersion, saved);
        }

        return saved;
    }

    private Optional<ReceiptDraft> findReplayedPatchDraft(
            UUID receiptId, UUID ownerId, String idempotencyKey, String requestHash) {
        String lookupSql =
                """
                SELECT status, command_type, request_hash, stored_response
                FROM receipt_commands
                WHERE owner_id = ? AND idempotency_key = ?
                """;
        List<Map<String, Object>> existingCmds =
                jdbcTemplate.queryForList(lookupSql, ownerId, idempotencyKey);
        if (existingCmds.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                resolveExistingPatchCommand(
                        existingCmds.get(0), receiptId, idempotencyKey, requestHash));
    }

    private Map<String, Object> acquireAndValidatePatchLock(UUID receiptId, UUID ownerId) {
        String lockSql =
                """
                SELECT r.id, r.owner_id, r.state, r.version,
                             d.id AS draft_id, d.version AS draft_version
                FROM receipts r
                JOIN receipt_drafts d ON r.id = d.receipt_id
                WHERE r.id = ?
                FOR UPDATE OF r, d
                """;
        List<Map<String, Object>> lockedRows = jdbcTemplate.queryForList(lockSql, receiptId);
        if (lockedRows.isEmpty()) {
            throw new NotFoundException("Receipt or review draft not found: " + receiptId);
        }
        Map<String, Object> lockedRow = lockedRows.get(0);
        UUID actualOwnerId = (UUID) lockedRow.get("owner_id");
        if (!ownerId.equals(actualOwnerId)) {
            throw new NotFoundException("Receipt or review draft not found: " + receiptId);
        }
        String stateStr = (String) lockedRow.get("state");
        if ("POSTED".equals(stateStr) || "CANCELLED".equals(stateStr)) {
            throw new ReceiptConflictException("Cannot patch draft for receipt in state: " + stateStr);
        }
        return lockedRow;
    }

    private Optional<ReceiptDraft> claimPatchIdempotencyUnderLock(
            UUID receiptId, UUID ownerId, String idempotencyKey, String requestHash) {
        Optional<ReceiptDraft> existing =
                findReplayedPatchDraft(receiptId, ownerId, idempotencyKey, requestHash);
        if (existing.isPresent()) {
            return existing;
        }
        int inserted =
                jdbcTemplate.update(
                        """
                        INSERT INTO receipt_commands (id, owner_id, idempotency_key, command_type, request_hash, status, created_at, updated_at)
                        VALUES (uuidv7(), ?, ?, 'PATCH_DRAFT', ?, 'STARTED', NOW(), NOW())
                        ON CONFLICT (owner_id, idempotency_key) DO NOTHING
                        """,
                        ownerId,
                        idempotencyKey,
                        requestHash);
        if (inserted == 0) {
            Optional<ReceiptDraft> raced =
                    findReplayedPatchDraft(receiptId, ownerId, idempotencyKey, requestHash);
            if (raced.isPresent()) {
                return raced;
            }
            throw new ReceiptConflictException(
                    "Concurrent draft patch in progress with the same idempotency key for receipt "
                            + receiptId);
        }
        return Optional.empty();
    }

    private ReceiptDraft resolveExistingPatchCommand(
            Map<String, Object> cmd, UUID receiptId, String idempotencyKey, String requestHash) {
        String existingHash = (String) cmd.get("request_hash");
        if (requestHash != null && !requestHash.equals(existingHash)) {
            throw new IdempotencyConflictException(
                    "Idempotency key reused with different request payload: " + idempotencyKey);
        }
        String status = (String) cmd.get("status");
        if ("SUCCEEDED".equals(status)) {
            Object storedResponse = cmd.get("stored_response");
            if (storedResponse != null) {
                Map<String, Object> map =
                        jsonCodec.read(
                                storedResponse.toString(), new TypeReference<Map<String, Object>>() {}, null);
                if (map != null
                        && map.get("receiptId") != null
                        && !receiptId.toString().equals(map.get("receiptId").toString())) {
                    throw new IdempotencyConflictException(
                            "Idempotency key was used for a different receipt: " + map.get("receiptId"));
                }
                if (map != null && map.containsKey("version")) {
                    return reconstructDraftFromSnapshot(map);
                }
            }
            return redesignedDraftRepo
                    .findByReceiptId(receiptId)
                    .orElseThrow(
                            () -> new NotFoundException("Draft not found for receipt: " + receiptId));
        }
        throw new ReceiptConflictException(
                "Draft patch request is already in progress or failed for receipt " + receiptId);
    }

    private void applyDraftPatch(
            ReceiptDraft draft, UpdateDraftPatchCommand patch, long nextVersion) {
        if (patch.providedFields() != null) {
            if (patch.providedFields().contains("merchantName")) {
                draft.setMerchantName(patch.merchantName());
            }
            if (patch.providedFields().contains("transactionDate")) {
                draft.setTransactionDate(patch.transactionDate());
            }
            if (patch.providedFields().contains("currency")) {
                draft.setCurrency(patch.currency());
            }
            if (patch.providedFields().contains("totalAmount")) {
                draft.setTotalAmount(patch.totalAmount());
            }
            if (patch.providedFields().contains("accountId")) {
                draft.setAccountId(patch.accountId());
            }
            if (patch.providedFields().contains("categoryId")) {
                draft.setCategoryId(patch.categoryId());
            }
            if (patch.providedFields().contains("note")) {
                draft.setNote(patch.note());
            }
        } else {
            if (patch.merchantName() != null) {
                draft.setMerchantName(patch.merchantName());
            }
            if (patch.transactionDate() != null) {
                draft.setTransactionDate(patch.transactionDate());
            }
            if (patch.currency() != null) {
                draft.setCurrency(patch.currency());
            }
            if (patch.totalAmount() != null) {
                draft.setTotalAmount(patch.totalAmount());
            }
            if (patch.accountId() != null) {
                draft.setAccountId(patch.accountId());
            }
            if (patch.categoryId() != null) {
                draft.setCategoryId(patch.categoryId());
            }
            if (patch.note() != null) {
                draft.setNote(patch.note());
            }
        }

        draft.setVersion(nextVersion);
        draft.setUpdatedAt(OffsetDateTime.now());
    }

    private ReceiptDraft persistDraftRevisionAndSummary(
            ReceiptDraft draft,
            UUID ownerId,
            UUID receiptId,
            UpdateDraftPatchCommand patch,
            long nextVersion) {
        if (patch.items() != null) {
            draftItemRepo.deleteByDraftId(draft.getId());
            for (DraftItemPatch itemPatch : patch.items()) {
                ReceiptDraftItem item = new ReceiptDraftItem();
                item.setId(UuidGenerator.nextUuid());
                item.setDraftId(draft.getId());
                item.setOrdinal(itemPatch.ordinal() != null ? itemPatch.ordinal() : 1);
                item.setLabel(itemPatch.label() != null ? itemPatch.label() : "");
                item.setQuantity(itemPatch.quantity() != null ? itemPatch.quantity() : BigDecimal.ONE);
                item.setUnitPrice(itemPatch.unitPrice());
                item.setAmount(itemPatch.amount() != null ? itemPatch.amount() : BigDecimal.ZERO);
                item.setCreatedAt(OffsetDateTime.now());
                draftItemRepo.save(item);
            }
        }

        ReceiptDraftRevision revision = new ReceiptDraftRevision();
        revision.setId(UuidGenerator.nextUuid());
        revision.setDraftId(draft.getId());
        revision.setVersion(nextVersion);
        revision.setActorId(ownerId);
        revision.setPatchData(jsonCodec.write(patch));
        revision.setReason("AUTOSAVE");
        revision.setCreatedAt(OffsetDateTime.now());
        draftRevisionRepo.save(revision);

        ReceiptDraft saved = redesignedDraftRepo.save(draft);

        receiptRepo
                .findById(receiptId)
                .ifPresent(
                        r -> {
                            r.setMerchantSummary(saved.getMerchantName());
                            r.setTotalSummary(saved.getTotalAmount());
                            r.setCurrencySummary(saved.getCurrency());
                            r.setTransactionDateSummary(saved.getTransactionDate());
                            r.setUpdatedAt(OffsetDateTime.now());
                            receiptRepo.save(r);
                        });
        return saved;
    }

    private void appendDraftUpdatedEvent(
            UUID receiptId, UUID draftId, UUID ownerId, long nextVersion) {
        long sequence = cursorService.allocateNextSequence(ownerId);
        Map<String, Object> payloadMap = new LinkedHashMap<>();
        payloadMap.put("receiptId", receiptId.toString());
        payloadMap.put("draftId", draftId.toString());
        payloadMap.put("version", nextVersion);
        payloadMap.put("sequence", sequence);
        String payload = jsonCodec.write(payloadMap);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        nextVersion,
                        "draft.updated",
                        payload);
        receiptEventRepo.save(event);
    }

    private void recordPatchIdempotencySuccess(
            UUID receiptId,
            UUID ownerId,
            String idempotencyKey,
            long nextVersion,
            ReceiptDraft saved) {
        Map<String, Object> responseMap = new LinkedHashMap<>();
        responseMap.put("receiptId", receiptId.toString());
        responseMap.put("draftId", saved.getId().toString());
        responseMap.put("version", nextVersion);
        responseMap.put("merchantName", saved.getMerchantName());
        responseMap.put(
                "transactionDate",
                saved.getTransactionDate() != null ? saved.getTransactionDate().toString() : null);
        responseMap.put("currency", saved.getCurrency());
        responseMap.put(
                "totalAmount", saved.getTotalAmount() != null ? saved.getTotalAmount().toString() : null);
        responseMap.put(
                "accountId", saved.getAccountId() != null ? saved.getAccountId().toString() : null);
        responseMap.put(
                "categoryId", saved.getCategoryId() != null ? saved.getCategoryId().toString() : null);
        responseMap.put("note", saved.getNote());
        responseMap.put("validationWarnings", saved.getValidationWarnings());
        responseMap.put("status", saved.getStatus());
        responseMap.put(
                "createdAt", saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : null);
        responseMap.put(
                "updatedAt", saved.getUpdatedAt() != null ? saved.getUpdatedAt().toString() : null);
        String responseJson = jsonCodec.write(responseMap);
        jdbcTemplate.update(
                """
                UPDATE receipt_commands
                SET status = 'SUCCEEDED',
                        stored_response = ?::jsonb,
                        updated_at = NOW()
                WHERE owner_id = ? AND idempotency_key = ?
                """,
                responseJson,
                ownerId,
                idempotencyKey);
    }

    /**
     * Cancels a receipt that is not yet posted.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @return cancelled receipt entity
     */
    @Transactional
    public Receipt cancelReceipt(UUID receiptId, UUID ownerId) {
        Receipt receipt =
                receiptRepo
                        .findById(receiptId)
                        .orElseThrow(() -> new NotFoundException("Receipt not found: " + receiptId));
        if (!receipt.getOwnerId().equals(ownerId)) {
            throw new NotFoundException("Receipt not found: " + receiptId);
        }
        if (receipt.getState() == ReceiptState.POSTED) {
            throw new ReceiptConflictException("Cannot cancel a receipt that is already posted");
        }

        receipt.setState(ReceiptState.CANCELLED);
        receipt.setUpdatedAt(OffsetDateTime.now());
        Receipt saved = receiptRepo.save(receipt);

        long sequence = cursorService.allocateNextSequence(ownerId);
        String payload =
                String.format(
                        "{\"receiptId\":\"%s\",\"state\":\"CANCELLED\",\"sequence\":%d}", receiptId, sequence);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        receipt.getVersion() != null ? receipt.getVersion() : 1L,
                        "receipt.cancelled",
                        payload);
        receiptEventRepo.save(event);

        return saved;
    }

    private String computeRequestHash(UUID receiptId, ReceiptConfirmCommand command) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String input =
                    String.format(
                            "CONFIRM_RECEIPT|%s|%s|%s|%s|%s|%s|%s|%s",
                            receiptId,
                            command.merchant() != null ? command.merchant() : "",
                            command.receiptDate(),
                            command.currency() != null ? command.currency().trim().toUpperCase(Locale.ROOT) : "",
                            command.totalAmount() != null ? command.totalAmount().toPlainString() : "",
                            command.accountId(),
                            command.categoryId(),
                            command.note() != null ? command.note() : "");
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hashBytes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to calculate request hash", e);
        }
    }

    private String computeRequestHash(
            UUID receiptId, long expectedVersion, UpdateDraftPatchCommand patch) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String input =
                    String.format("PATCH_DRAFT|%s|%d|%s", receiptId, expectedVersion, jsonCodec.write(patch));
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hashBytes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to calculate request hash for patch draft", e);
        }
    }

    private UUID extractTransactionId(UUID receiptId, Object storedResponse) {
        if (storedResponse == null) {
            return null;
        }
        String json = storedResponse.toString();
        Map<String, Object> map =
                jsonCodec.read(json, new TypeReference<Map<String, Object>>() {}, null);
        if (map != null && map.get("transactionId") != null) {
            Object storedReceiptId = map.get("receiptId");
            if (storedReceiptId != null && !receiptId.toString().equals(storedReceiptId.toString())) {
                throw new IdempotencyConflictException(
                        "Idempotency key was used for a different receipt: " + storedReceiptId);
            }
            return UUID.fromString(map.get("transactionId").toString());
        }
        throw new IllegalStateException(
                "Unable to parse transactionId from stored_response: " + storedResponse);
    }

    /**
     * Reconstructs a {@link ReceiptDraft} from an idempotently stored snapshot map.
     *
     * @param map JSON-deserialized snapshot map
     * @return restored draft instance reflecting exact state at command execution
     */
    private ReceiptDraft reconstructDraftFromSnapshot(Map<String, Object> map) {
        ReceiptDraft draft = new ReceiptDraft();
        if (map.get("draftId") != null) {
            draft.setId(UUID.fromString(map.get("draftId").toString()));
        } else if (map.get("id") != null) {
            draft.setId(UUID.fromString(map.get("id").toString()));
        }
        if (map.get("receiptId") != null) {
            draft.setReceiptId(UUID.fromString(map.get("receiptId").toString()));
        }
        if (map.get("version") != null) {
            draft.setVersion(((Number) map.get("version")).longValue());
        }
        draft.setMerchantName((String) map.get("merchantName"));
        if (map.get("transactionDate") != null) {
            draft.setTransactionDate(LocalDate.parse(map.get("transactionDate").toString()));
        }
        draft.setCurrency((String) map.get("currency"));
        if (map.get("totalAmount") != null) {
            draft.setTotalAmount(new BigDecimal(map.get("totalAmount").toString()));
        }
        if (map.get("accountId") != null) {
            draft.setAccountId(UUID.fromString(map.get("accountId").toString()));
        }
        if (map.get("categoryId") != null) {
            draft.setCategoryId(UUID.fromString(map.get("categoryId").toString()));
        }
        draft.setNote((String) map.get("note"));
        if (map.get("validationWarnings") != null) {
            draft.setValidationWarnings(map.get("validationWarnings").toString());
        }
        if (map.get("status") != null) {
            draft.setStatus(map.get("status").toString());
        }
        if (map.get("createdAt") != null) {
            draft.setCreatedAt(OffsetDateTime.parse(map.get("createdAt").toString()));
        }
        if (map.get("updatedAt") != null) {
            draft.setUpdatedAt(OffsetDateTime.parse(map.get("updatedAt").toString()));
        }
        return draft;
    }

    /** Patch payload for debounced draft autosave updates. */
    public record UpdateDraftPatchCommand(
            Set<String> providedFields,
            String merchantName,
            LocalDate transactionDate,
            String currency,
            BigDecimal totalAmount,
            UUID accountId,
            UUID categoryId,
            String note,
            List<DraftItemPatch> items) {

        public UpdateDraftPatchCommand(
                String merchantName,
                LocalDate transactionDate,
                String currency,
                BigDecimal totalAmount,
                UUID accountId,
                UUID categoryId,
                String note,
                List<DraftItemPatch> items) {
            this(
                    null,
                    merchantName,
                    transactionDate,
                    currency,
                    totalAmount,
                    accountId,
                    categoryId,
                    note,
                    items);
        }
    }

    /** Individual line item in an autosave patch. */
    public record DraftItemPatch(
            Integer ordinal,
            String label,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal amount) {}
}
