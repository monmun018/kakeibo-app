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
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand.SourceDetails;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.ValidateTransactionCategoryCommand;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Change;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Snapshot;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.port.ReceiptConfigurationPort;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort.JobQueuedEvent;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.contexts.reporting.application.MonthlySnapshotCommandService;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

/** Owns synchronous Receipt mutations from upload registration through ledger confirmation. */
@Service
@RequiredArgsConstructor
public class ReceiptCommandService {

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
  private final ReceiptConfigurationPort configuration;
  private final ReceiptEventOutboxPort eventOutbox;
  private final ReceiptMetricsPort metrics;
  private final ReceiptResultMapper resultMapper;
  private final ReceiptAuditTrail auditTrail;
  private final ReceiptJsonCodec jsonCodec;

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
    ReceiptSession session =
        receiptSessions
            .findOwnedForUpdate(command.receiptId(), command.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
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
      monthlyReports.rebuildMonth(command.userId(), transactionDate);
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
}
