package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.DRAFT_ACTIVE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AI_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_REQUIRED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_FILE_TYPE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_OCR_REQUEST_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_PROCESSING_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_QUEUED_TIMEOUT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_ERROR;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import kakeibo.contexts.ledger.account.application.WalletAccountApplicationService;
import kakeibo.contexts.ledger.transaction.application.CanonicalTransactionApplicationService;
import kakeibo.contexts.ledger.transaction.application.port.TransactionAccountPort;
import kakeibo.contexts.ledger.transaction.application.port.TransactionCategoryPort;
import kakeibo.contexts.ledger.transaction.application.port.TransactionCategoryPort.OwnedCategory;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ConfirmDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.DraftItemResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.PreviewResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ProcessingAuditResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptListItemResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.WarningResult;
import kakeibo.contexts.receipt.application.port.ReceiptConfigurationPort;
import kakeibo.contexts.receipt.application.port.ReceiptConfirmationStore;
import kakeibo.contexts.receipt.application.port.ReceiptDraftStore;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort.JobQueuedEvent;
import kakeibo.contexts.receipt.application.port.ReceiptJobStore;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrAuditMetadata;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrProcessingResult;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.StoredReceiptFile;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenPort;
import kakeibo.contexts.receipt.application.port.ReceiptSessionStore;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParserAuditMetadata;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.contexts.reporting.application.MonthlyReportSnapshotApplicationService;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Centralizes receipt workflow policies and mappings shared by multiple use cases while depending
 * only on application-owned ports and other contexts' application contracts.
 */
@Component
@RequiredArgsConstructor
public class ReceiptOcrUseCaseSupport {

  private static final Logger log = LoggerFactory.getLogger(ReceiptOcrUseCaseSupport.class);
  private static final int IDEMPOTENCY_KEY_MAX = 120;
  private static final DateTimeFormatter CURSOR_TIME_FORMAT =
      DateTimeFormatter.ISO_OFFSET_DATE_TIME;

  private final ReceiptSessionStore receiptSessions;
  private final ReceiptJobStore receiptJobs;
  private final ReceiptDraftStore receiptDrafts;
  private final ReceiptConfirmationStore receiptConfirmations;
  private final IdentityUserAccessPort identityUsers;
  private final TransactionAccountPort accounts;
  private final TransactionCategoryPort categories;
  private final CanonicalTransactionApplicationService canonicalTransactionApplicationService;
  private final WalletAccountApplicationService walletAccountApplicationService;
  private final MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;
  private final ReceiptObjectStoragePort objectStorage;
  private final ReceiptConfigurationPort configuration;
  private final ReceiptOcrPort ocrProcessor;
  private final ReceiptTextParserPort receiptTextParser;
  private final ObjectMapper objectMapper;
  private final ReceiptEventOutboxPort eventOutbox;
  private final ReceiptPreviewTokenPort previewTokens;
  private final ReceiptMetricsPort metrics;

  ReceiptSessionStore receiptSessions() {
    return receiptSessions;
  }

  ReceiptJobStore receiptJobs() {
    return receiptJobs;
  }

  ReceiptDraftStore receiptDrafts() {
    return receiptDrafts;
  }

  ReceiptConfirmationStore receiptConfirmations() {
    return receiptConfirmations;
  }

  TransactionAccountPort accounts() {
    return accounts;
  }

  TransactionCategoryPort categories() {
    return categories;
  }

  CanonicalTransactionApplicationService canonicalTransactionApplicationService() {
    return canonicalTransactionApplicationService;
  }

  WalletAccountApplicationService walletAccountApplicationService() {
    return walletAccountApplicationService;
  }

  MonthlyReportSnapshotApplicationService monthlyReportSnapshotService() {
    return monthlyReportSnapshotService;
  }

  ReceiptObjectStoragePort objectStorage() {
    return objectStorage;
  }

  ReceiptConfigurationPort configuration() {
    return configuration;
  }

  ReceiptOcrPort ocrProcessor() {
    return ocrProcessor;
  }

  ReceiptTextParserPort receiptTextParser() {
    return receiptTextParser;
  }

  ReceiptPreviewTokenPort previewTokens() {
    return previewTokens;
  }

  ReceiptMetricsPort metrics() {
    return metrics;
  }

  /** Rejects commands whose actor no longer exists in the identity context. */
  public void requireUser(UUID userId) {
    identityUsers.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
  }

  /** Validates declared media type and size before storage or OCR side effects occur. */
  public void validateDeclaredFile(String contentType, long sizeBytes) {
    if (sizeBytes <= 0) {
      throw new IllegalArgumentException("EMPTY_FILE");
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
   * Detects supported content from bytes first, then a PDF extension, and finally the caller's
   * declared fallback. The result is later compared with registration metadata.
   */
  public String sniffContentType(byte[] bytes, String fileName, String fallback) {
    try {
      String guessed =
          java.net.URLConnection.guessContentTypeFromStream(new ByteArrayInputStream(bytes));
      if (guessed != null) {
        return guessed;
      }
    } catch (Exception ignored) {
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

  /** Appends the queued-job fact that must commit atomically with receipt and job state. */
  public void persistOutbox(ReceiptProcessingJob job, ReceiptSession session, OffsetDateTime now) {
    eventOutbox.appendJobQueued(
        new JobQueuedEvent(
            job.getId(),
            session.getId(),
            session.getUserId(),
            session.getObjectKey(),
            job.getAttemptNo(),
            now));
  }

  /** Builds a list projection and issues preview access only when content remains available. */
  public ReceiptListItemResult toListItem(ReceiptSession session, OffsetDateTime now) {
    PreviewResult preview = buildPreview(session, now);
    return new ReceiptListItemResult(
        session.getId(),
        session.getUploadedAt(),
        session.getReceiptStatus(),
        session.getMerchantPreview(),
        session.getTotalPreview(),
        session.getCurrencyPreview(),
        preview != null ? preview.url() : null,
        preview != null ? preview.expiresAt() : null,
        session.isRetryable());
  }

  /**
   * Issues a scoped preview link for a supported, existing object.
   *
   * @return preview metadata, or {@code null} when the receipt cannot be previewed
   */
  public PreviewResult buildPreview(ReceiptSession session, OffsetDateTime now) {
    if (session.getObjectKey() == null
        || !isPreviewable(session.getOriginalContentType())
        || !objectStorage.exists(session.getObjectKey())) {
      return null;
    }
    Duration ttl = Duration.ofMinutes(configuration.previewUrlTtlMinutes());
    OffsetDateTime expiresAt = now.plus(ttl);
    String token = previewTokens.generate(session.getUserId(), session.getId(), ttl);
    String url = "/receipts/" + session.getId() + "/preview/content?token=" + token;
    return new PreviewResult(url, expiresAt, session.getOriginalContentType());
  }

  /** Restricts preview issuance to media types rendered by the current client contract. */
  public boolean isPreviewable(String contentType) {
    String normalized = normalizeContentType(contentType);
    return "image/jpeg".equals(normalized)
        || "image/png".equals(normalized)
        || "application/pdf".equals(normalized);
  }

  /**
   * Selects the newest processing attempt according to the history order guaranteed by the port.
   */
  public ReceiptProcessingJob latestJob(UUID receiptId) {
    return receiptJobs.findAll(receiptId).stream().findFirst().orElse(null);
  }

  /** Maps persisted draft state to the editable boundary result, including optimistic version. */
  public ReceiptDraftResult toDraftResult(ReceiptDraft draft) {
    List<DraftItemResult> items =
        readJson(draft.getItemsJson(), new TypeReference<List<DraftItemResult>>() {}, List.of());
    List<WarningResult> warnings = readWarnings(draft.getWarningsJson());
    return new ReceiptDraftResult(
        draft.getId(),
        draft.getReceipt().getId(),
        draft.getMerchantName(),
        draft.getPurchasedAt(),
        draft.getCurrency(),
        draft.getSubtotal(),
        draft.getTax(),
        draft.getTotal(),
        draft.getCategoryId(),
        items,
        warnings,
        draft.getConfidenceScore(),
        toAuditResult(draft),
        versionOf(draft),
        draft.getUpdatedAt(),
        STATUS_READY_FOR_REVIEW.equals(draft.getReceipt().getReceiptStatus()));
  }

  /**
   * Captures provider identity before processing so failures and completed drafts share
   * attribution.
   */
  public ProcessingAuditSnapshot captureAuditSnapshot(List<StoredReceiptFile> files) {
    OcrAuditMetadata ocrMetadata = ocrProcessor.auditMetadata(files);
    ParserAuditMetadata parserMetadata = receiptTextParser.auditMetadata();
    return new ProcessingAuditSnapshot(
        ocrMetadata.provider(),
        ocrMetadata.engine(),
        parserMetadata.provider(),
        trimToNull(parserMetadata.modelName(), 120),
        trimToNull(parserMetadata.promptVersion(), 40));
  }

  /** Copies one immutable audit snapshot to the session and current processing attempt. */
  public void applyAuditMetadata(
      ReceiptSession session, ReceiptProcessingJob job, ProcessingAuditSnapshot snapshot) {
    session.setOcrProvider(trimToNull(snapshot.ocrProvider(), 80));
    session.setOcrEngine(trimToNull(snapshot.ocrEngine(), 120));
    session.setParserProvider(trimToNull(snapshot.parserProvider(), 80));
    session.setParserModel(trimToNull(snapshot.parserModel(), 120));
    session.setParserPromptVersion(trimToNull(snapshot.parserPromptVersion(), 40));
    job.setOcrProvider(trimToNull(snapshot.ocrProvider(), 80));
    job.setOcrEngine(trimToNull(snapshot.ocrEngine(), 120));
    job.setParserProvider(trimToNull(snapshot.parserProvider(), 80));
    job.setParserModel(trimToNull(snapshot.parserModel(), 120));
    job.setParserPromptVersion(trimToNull(snapshot.parserPromptVersion(), 40));
  }

  /** Copies the processing attribution used to produce a draft. */
  public void applyAuditMetadata(ReceiptDraft draft, ProcessingAuditSnapshot snapshot) {
    draft.setOcrProvider(trimToNull(snapshot.ocrProvider(), 80));
    draft.setOcrEngine(trimToNull(snapshot.ocrEngine(), 120));
    draft.setParserProvider(trimToNull(snapshot.parserProvider(), 80));
    draft.setParserModel(trimToNull(snapshot.parserModel(), 120));
    draft.setParserPromptVersion(trimToNull(snapshot.parserPromptVersion(), 40));
  }

  /** Maps session attribution to an API result, omitting an entirely empty attribution set. */
  public ProcessingAuditResult toAuditResult(ReceiptSession session) {
    return toAuditResult(
        session.getOcrProvider(),
        session.getOcrEngine(),
        session.getParserProvider(),
        session.getParserModel(),
        session.getParserPromptVersion());
  }

  /** Maps job attribution to an API result, omitting an entirely empty attribution set. */
  public ProcessingAuditResult toAuditResult(ReceiptProcessingJob job) {
    return toAuditResult(
        job.getOcrProvider(),
        job.getOcrEngine(),
        job.getParserProvider(),
        job.getParserModel(),
        job.getParserPromptVersion());
  }

  /** Maps draft attribution to an API result, omitting an entirely empty attribution set. */
  public ProcessingAuditResult toAuditResult(ReceiptDraft draft) {
    return toAuditResult(
        draft.getOcrProvider(),
        draft.getOcrEngine(),
        draft.getParserProvider(),
        draft.getParserModel(),
        draft.getParserPromptVersion());
  }

  /**
   * Collapses absent audit fields to {@code null} so clients can distinguish missing attribution.
   */
  private ProcessingAuditResult toAuditResult(
      String ocrProvider,
      String ocrEngine,
      String parserProvider,
      String parserModel,
      String parserPromptVersion) {
    if ((ocrProvider == null || ocrProvider.isBlank())
        && (ocrEngine == null || ocrEngine.isBlank())
        && (parserProvider == null || parserProvider.isBlank())
        && (parserModel == null || parserModel.isBlank())
        && (parserPromptVersion == null || parserPromptVersion.isBlank())) {
      return null;
    }
    return new ProcessingAuditResult(
        ocrProvider, ocrEngine, parserProvider, parserModel, parserPromptVersion);
  }

  /** Captures editable values before mutation so a version-to-version correction can be audited. */
  public DraftSnapshot snapshotDraft(ReceiptDraft draft) {
    return new DraftSnapshot(
        draft.getMerchantName(),
        draft.getPurchasedAt(),
        draft.getCurrency(),
        draft.getSubtotal(),
        draft.getTax(),
        draft.getTotal(),
        draft.getCategoryId(),
        readDraftItems(draft));
  }

  /** Produces field-level replacements between a captured draft version and its current state. */
  public List<CorrectionEntry> buildCorrections(DraftSnapshot before, ReceiptDraft after) {
    List<CorrectionEntry> corrections = new ArrayList<>();
    addCorrection(corrections, "merchantName", before.merchantName(), after.getMerchantName());
    addCorrection(corrections, "purchasedAt", before.purchasedAt(), after.getPurchasedAt());
    addCorrection(corrections, "currency", before.currency(), after.getCurrency());
    addCorrection(corrections, "subtotal", before.subtotal(), after.getSubtotal());
    addCorrection(corrections, "tax", before.tax(), after.getTax());
    addCorrection(corrections, "total", before.total(), after.getTotal());
    addCorrection(corrections, "categoryId", before.categoryId(), after.getCategoryId());
    List<DraftItemResult> afterItems = readDraftItems(after);
    if (!Objects.equals(before.items(), afterItems)) {
      corrections.add(new CorrectionEntry("items", "replace", before.items(), afterItems));
    }
    return corrections;
  }

  /** Persists a correction only when at least one audited field changed. */
  public void recordDraftCorrections(
      ReceiptDraft draft, DraftSnapshot before, long sourceVersion, OffsetDateTime createdAt) {
    List<CorrectionEntry> corrections = buildCorrections(before, draft);
    if (corrections.isEmpty()) {
      return;
    }
    ReceiptDraftCorrection correction = new ReceiptDraftCorrection();
    correction.setDraft(draft);
    correction.setReceipt(draft.getReceipt());
    correction.setUserId(draft.getReceipt().getUserId());
    correction.setSourceVersion(sourceVersion);
    correction.setTargetVersion(versionOf(draft));
    correction.setStatus("RECORDED");
    correction.setCorrectionsJson(writeJson(corrections));
    correction.setCreatedAt(createdAt);
    receiptDrafts.saveCorrection(correction);
  }

  /** Adds a replacement entry only when semantic equality detects a field change. */
  private void addCorrection(
      List<CorrectionEntry> corrections, String field, Object before, Object after) {
    if (!Objects.equals(before, after)) {
      corrections.add(new CorrectionEntry(field, "replace", before, after));
    }
  }

  public List<WarningResult> readWarnings(String warningsJson) {
    return readJson(warningsJson, new TypeReference<List<WarningResult>>() {}, List.of());
  }

  public List<DraftItemResult> readDraftItems(ReceiptDraft draft) {
    return readJson(draft.getItemsJson(), new TypeReference<List<DraftItemResult>>() {}, List.of());
  }

  /** Deserializes JSON defensively, returning the supplied fallback for missing or invalid data. */
  public <T> T readJson(String json, TypeReference<T> type, T fallback) {
    if (json == null || json.isBlank()) {
      return fallback;
    }
    try {
      return objectMapper.readValue(json, type);
    } catch (Exception ex) {
      return fallback;
    }
  }

  /** Serializes application audit data and fails the command if durable JSON cannot be produced. */
  public String writeJson(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException ex) {
      throw new IllegalStateException("Failed to write JSON");
    }
  }

  /** Treats a not-yet-persisted optimistic version as version zero. */
  public Long versionOf(ReceiptDraft draft) {
    return draft.getVersion() == null ? 0L : draft.getVersion();
  }

  /** Persists a session/job stage transition together with heartbeat and start timestamps. */
  public void setStage(
      ReceiptSession session,
      ReceiptProcessingJob job,
      String jobStatus,
      String stage,
      OffsetDateTime now) {
    session.setProcessingStage(stage);
    session.setLastStageUpdatedAt(now);
    session.setUpdatedAt(now);
    job.setJobStatus(jobStatus);
    job.setStage(stage);
    job.setLastHeartbeatAt(now);
    if (job.getStartedAt() == null) {
      job.setStartedAt(now);
    }
    job.setUpdatedAt(now);
    receiptSessions.save(session);
    receiptJobs.save(job);
  }

  /** Creates or replaces the current draft from merged OCR/parser output and audit attribution. */
  public ReceiptDraft upsertDraft(
      ReceiptSession session, OcrProcessingResult result, ProcessingAuditSnapshot auditSnapshot) {
    ReceiptDraft draft =
        receiptDrafts.findByReceiptId(session.getId()).orElseGet(ReceiptDraft::new);
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    if (draft.getId() == null) {
      draft.setReceipt(session);
      draft.setDraftStatus(DRAFT_ACTIVE);
      draft.setCreatedAt(now);
      draft.setWarningsJson("[]");
      draft.setItemsJson("[]");
    }
    draft.setMerchantName(trimToNull(result.merchantName(), 160));
    draft.setPurchasedAt(result.purchasedAt());
    draft.setCurrency(
        result.currency() != null ? result.currency().toUpperCase(Locale.ROOT) : "JPY");
    draft.setSubtotal(result.subtotal());
    draft.setTax(result.tax());
    draft.setTotal(result.total());
    draft.setItemsJson(
        writeJson(
            result.items().stream()
                .map(
                    item ->
                        new DraftItemResult(
                            item.name(), item.qty(), item.unitPrice(), item.amount()))
                .toList()));
    draft.setWarningsJson(
        writeJson(
            result.warnings().stream()
                .map(warning -> new WarningResult(warning.code(), warning.message()))
                .toList()));
    draft.setConfidenceScore(result.confidenceScore());
    applyAuditMetadata(draft, auditSnapshot);
    draft.setRawOcrTextRef(writeRawPayload(session, "ocr.txt", result.rawText()));
    draft.setRawAiOutputRef(writeRawPayload(session, "ai.json", result.rawLlmOutput()));
    draft.setUpdatedAt(now);
    return receiptDrafts.save(draft);
  }

  /**
   * Stores non-blank raw diagnostic content outside the relational model.
   *
   * @return the private object reference, or {@code null} when no content was supplied
   */
  public String writeRawPayload(ReceiptSession session, String fileName, String content) {
    if (content == null || content.isBlank()) {
      return null;
    }
    String key = objectStorage.buildRawPayloadKey(session.getUserId(), session.getId(), fileName);
    objectStorage.writeString(key, content);
    return key;
  }

  /**
   * Combines parser fields with OCR provenance, concatenates warnings, and averages the available
   * confidence scores without discarding a single-source score.
   */
  public OcrProcessingResult mergeResults(
      OcrProcessingResult ocrResult, ParsedReceiptResult parsedResult) {
    List<kakeibo.contexts.receipt.application.port.ReceiptOcrPort.WarningResult> warnings =
        new ArrayList<>();
    warnings.addAll(ocrResult.warnings());
    warnings.addAll(parsedResult.warnings());

    BigDecimal confidence = parsedResult.confidenceScore();
    if (confidence == null) {
      confidence = ocrResult.confidenceScore();
    } else if (ocrResult.confidenceScore() != null) {
      confidence =
          confidence
              .add(ocrResult.confidenceScore())
              .divide(new BigDecimal("2"), 4, RoundingMode.HALF_UP);
    }

    return new OcrProcessingResult(
        ocrResult.rawText(),
        parsedResult.rawLlmOutput(),
        parsedResult.parsedJson(),
        parsedResult.merchantName(),
        parsedResult.purchasedAt(),
        parsedResult.currency(),
        parsedResult.subtotal(),
        parsedResult.tax(),
        parsedResult.total(),
        parsedResult.items(),
        warnings,
        confidence);
  }

  /** Records one consistent terminal failure across session, job and metrics state. */
  public void markFailed(
      ReceiptSession session,
      ReceiptProcessingJob job,
      String failedStage,
      String errorCode,
      String message) {
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    log.warn(
        "Receipt OCR failed receiptId={} jobId={} stage={} errorCode={} message={}",
        session.getId(),
        job.getId(),
        failedStage,
        errorCode,
        message);
    metrics.recordFailure(failedStage, errorCode);
    session.setReceiptStatus(STATUS_FAILED);
    session.setProcessingStage(STAGE_ERROR);
    session.setErrorCode(errorCode);
    session.setErrorMessage(trimToNull(message, 500));
    session.setRetryable(isRetryableError(errorCode));
    session.setCompletedAt(now);
    session.setLastStageUpdatedAt(now);
    session.setUpdatedAt(now);
    receiptSessions.save(session);

    job.setJobStatus(JOB_FAILED);
    job.setStage(failedStage == null ? STAGE_ERROR : failedStage);
    job.setErrorCode(errorCode);
    job.setErrorMessage(trimToNull(message, 500));
    job.setRetryable(isRetryableError(errorCode));
    job.setFinishedAt(now);
    job.setLastHeartbeatAt(now);
    job.setUpdatedAt(now);
    receiptJobs.save(job);
  }

  /** Defines which stable processing errors may be scheduled for another attempt. */
  public boolean isRetryableError(String errorCode) {
    return ERROR_AWAITING_UPLOAD_TIMEOUT.equals(errorCode)
        || ERROR_QUEUED_TIMEOUT.equals(errorCode)
        || ERROR_OCR_REQUEST_FAILED.equals(errorCode)
        || ERROR_AI_REQUEST_FAILED.equals(errorCode)
        || ERROR_PROCESSING_TIMEOUT.equals(errorCode);
  }

  /** Expands the supported merchant placeholder and supplies a safe default note template. */
  public String renderNote(String template, ReceiptDraft draft) {
    String base = template == null || template.isBlank() ? "{merchant} / receipt OCR" : template;
    return base.replace(
        "{merchant}", draft.getMerchantName() == null ? "receipt" : draft.getMerchantName());
  }

  /** Resolves an explicit category before the fallback and enforces ownership when one exists. */
  public OwnedCategory resolveCategory(UUID userId, UUID categoryId, UUID fallbackId) {
    UUID resolvedId = categoryId != null ? categoryId : fallbackId;
    if (resolvedId == null) {
      return null;
    }
    return categories.requireOwned(userId, resolvedId);
  }

  /** Rejects negative monetary input while preserving the caller's scale. */
  public BigDecimal nonNegative(String field, BigDecimal value) {
    if (value.compareTo(BigDecimal.ZERO) < 0) {
      throw new IllegalArgumentException(field + " must be non-negative");
    }
    return value;
  }

  /** Normalizes and bounds the key used to serialize confirmation attempts. */
  public String normalizeIdempotencyKey(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new IllegalArgumentException(ERROR_IDEMPOTENCY_KEY_REQUIRED);
    }
    String normalized = raw.trim();
    if (normalized.length() > IDEMPOTENCY_KEY_MAX) {
      throw new IllegalArgumentException(ERROR_IDEMPOTENCY_KEY_REQUIRED);
    }
    return normalized;
  }

  /**
   * Produces a stable hash of confirmation inputs whose change would make reuse of an idempotency
   * key unsafe.
   */
  public String buildRequestHash(ConfirmDraftCommand command) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256")
              .digest(
                  writeJson(
                          Map.of(
                              "accountId", command.accountId(),
                              "categoryId", command.categoryId(),
                              "noteTemplate", command.noteTemplate(),
                              "txnDateOverride", command.txnDateOverride(),
                              "expectedDraftVersion", command.expectedDraftVersion()))
                      .getBytes(StandardCharsets.UTF_8));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    } catch (Exception ex) {
      throw new IllegalStateException("Cannot hash request");
    }
  }

  public String normalizeContentType(String contentType) {
    return contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
  }

  public String normalizeFileName(String fileName) {
    return fileName == null ? "" : fileName.trim();
  }

  /**
   * Trims optional text, collapses blanks to {@code null}, and enforces persisted length limits.
   */
  public String trimToNull(String value, int maxLength) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
  }

  /** Encodes chronology and identity into an opaque URL-safe pagination cursor. */
  public String encodeCursor(OffsetDateTime createdAt, UUID id) {
    String raw = CURSOR_TIME_FORMAT.format(createdAt) + "|" + id;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Decodes the opaque pagination cursor.
   *
   * @throws IllegalArgumentException when the cursor is malformed or contains invalid values
   */
  public Cursor decodeCursor(String cursor) {
    if (cursor == null || cursor.isBlank()) {
      return null;
    }
    try {
      String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
      String[] parts = decoded.split("\\|", 2);
      return new Cursor(
          OffsetDateTime.parse(parts[0], CURSOR_TIME_FORMAT), UUID.fromString(parts[1]));
    } catch (Exception ex) {
      throw new IllegalArgumentException("Invalid cursor");
    }
  }

  /** Stable chronology tuple carried by an opaque receipt-list cursor. */
  public record Cursor(OffsetDateTime createdAt, UUID id) {}

  /** Editable draft values captured before an optimistic update. */
  public record DraftSnapshot(
      String merchantName,
      java.time.LocalDate purchasedAt,
      String currency,
      BigDecimal subtotal,
      BigDecimal tax,
      BigDecimal total,
      UUID categoryId,
      List<DraftItemResult> items) {}

  /** Immutable provider attribution shared by session, job and resulting draft. */
  public record ProcessingAuditSnapshot(
      String ocrProvider,
      String ocrEngine,
      String parserProvider,
      String parserModel,
      String parserPromptVersion) {}

  /** One auditable semantic change between two draft versions. */
  public record CorrectionEntry(String field, String changeType, Object before, Object after) {}
}
