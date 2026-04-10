package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.CONFIRM_STARTED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.CONFIRM_SUCCEEDED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.DRAFT_ACTIVE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.DRAFT_CONFIRMED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_AI_REQUEST_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_NOT_READY;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_CONFLICT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_REQUIRED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_INVALID_FILE_TYPE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_OCR_REQUEST_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_PREVIEW_ACCESS_DENIED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_PROCESSING_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_QUEUED_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_RUNNING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_AI_DONE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_AI_PARSING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_DRAFT_READY;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_ERROR;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountRepository;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ConfirmDraftCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.DraftItemResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.PreviewResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ProcessingAuditResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptListItemResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.WarningResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingException;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser.ParserAuditMetadata;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser.ParsedReceiptResult;
import com.example.kakeibo.contexts.receipt.infrastructure.messaging.ReceiptOcrJobQueuedEvent;
import com.example.kakeibo.contexts.receipt.infrastructure.observability.ReceiptOcrMetrics;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.OcrAuditMetadata;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.OcrProcessingResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.StoredReceiptFile;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptObjectStorage;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptConfirmRequestRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftCorrectionEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftCorrectionRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionRepository;
import com.example.kakeibo.contexts.reporting.application.MonthlyReportSnapshotApplicationService;
import com.example.kakeibo.contexts.transactions.application.CanonicalTransactionApplicationService;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import com.example.kakeibo.platform.security.JwtService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReceiptOcrUseCaseSupport {

    private static final Logger log = LoggerFactory.getLogger(ReceiptOcrUseCaseSupport.class);
    private static final int IDEMPOTENCY_KEY_MAX = 120;
    private static final DateTimeFormatter CURSOR_TIME_FORMAT = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final ReceiptSessionRepository receiptSessionRepository;
    private final ReceiptProcessingJobRepository receiptProcessingJobRepository;
    private final ReceiptDraftRepository receiptDraftRepository;
    private final ReceiptDraftCorrectionRepository receiptDraftCorrectionRepository;
    private final ReceiptConfirmRequestRepository receiptConfirmRequestRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final TransactionRepository transactionRepository;
    private final CanonicalTransactionApplicationService canonicalTransactionApplicationService;
    private final WalletAccountApplicationService walletAccountApplicationService;
    private final MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;
    private final ReceiptObjectStorage objectStorage;
    private final ReceiptOcrProperties properties;
    private final OcrProcessor ocrProcessor;
    private final ReceiptTextParser receiptTextParser;
    private final ObjectMapper objectMapper;
    private final OutboxEventRepository outboxEventRepository;
    private final JwtService jwtService;
    private final ReceiptOcrMetrics metrics;

    public ReceiptSessionRepository receiptSessionRepository() {
        return receiptSessionRepository;
    }

    public ReceiptProcessingJobRepository receiptProcessingJobRepository() {
        return receiptProcessingJobRepository;
    }

    public ReceiptDraftRepository receiptDraftRepository() {
        return receiptDraftRepository;
    }

    public ReceiptConfirmRequestRepository receiptConfirmRequestRepository() {
        return receiptConfirmRequestRepository;
    }

    public ReceiptDraftCorrectionRepository receiptDraftCorrectionRepository() {
        return receiptDraftCorrectionRepository;
    }

    public AccountRepository accountRepository() {
        return accountRepository;
    }

    public CategoryRepository categoryRepository() {
        return categoryRepository;
    }

    public TransactionRepository transactionRepository() {
        return transactionRepository;
    }

    public CanonicalTransactionApplicationService canonicalTransactionApplicationService() {
        return canonicalTransactionApplicationService;
    }

    public WalletAccountApplicationService walletAccountApplicationService() {
        return walletAccountApplicationService;
    }

    public MonthlyReportSnapshotApplicationService monthlyReportSnapshotService() {
        return monthlyReportSnapshotService;
    }

    public ReceiptObjectStorage objectStorage() {
        return objectStorage;
    }

    public ReceiptOcrProperties properties() {
        return properties;
    }

    public OcrProcessor ocrProcessor() {
        return ocrProcessor;
    }

    public ReceiptTextParser receiptTextParser() {
        return receiptTextParser;
    }

    public JwtService jwtService() {
        return jwtService;
    }

    public ReceiptOcrMetrics metrics() {
        return metrics;
    }

    public UserEntity findUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    public void validateDeclaredFile(String contentType, long sizeBytes) {
        if (sizeBytes <= 0) {
            throw new IllegalArgumentException("EMPTY_FILE");
        }
        if (sizeBytes > properties.getMaxFileSizeBytes()) {
            throw new IllegalArgumentException("FILE_TOO_LARGE");
        }
        String normalized = normalizeContentType(contentType);
        boolean allowed = properties.getAllowedContentTypes().stream()
                .map(this::normalizeContentType)
                .anyMatch(normalized::equals);
        if (!allowed) {
            throw new IllegalArgumentException(ERROR_INVALID_FILE_TYPE);
        }
    }

    public String sniffContentType(byte[] bytes, String fileName, String fallback) {
        try {
            String guessed = java.net.URLConnection.guessContentTypeFromStream(new ByteArrayInputStream(bytes));
            if (guessed != null) {
                return guessed;
            }
        } catch (Exception ignored) {
        }
        if (bytes.length >= 4 && bytes[0] == 0x25 && bytes[1] == 0x50 && bytes[2] == 0x44 && bytes[3] == 0x46) {
            return "application/pdf";
        }
        if (bytes.length >= 4 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "image/png";
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return "application/pdf";
        }
        return fallback == null ? "" : fallback;
    }

    public void persistOutbox(ReceiptProcessingJobEntity job, ReceiptSessionEntity session, OffsetDateTime now) {
        ReceiptOcrJobQueuedEvent event = new ReceiptOcrJobQueuedEvent(
                job.getId(),
                session.getId(),
                session.getUser().getId(),
                session.getObjectKey(),
                job.getAttemptNo(),
                now);
        OutboxEventEntity outbox = new OutboxEventEntity();
        outbox.setEventId(UUID.randomUUID());
        outbox.setEventType("ReceiptOcrJobQueued");
        outbox.setEventVersion(1);
        outbox.setRoutingKey(properties.getRoutingKey());
        outbox.setAggregateId(session.getId());
        outbox.setUserId(session.getUser().getId());
        outbox.setPayloadJson(writeJson(event));
        outbox.setStatus("PENDING");
        outbox.setRetryCount(0);
        outbox.setCreatedAt(now);
        outbox.setUpdatedAt(now);
        outboxEventRepository.save(outbox);
    }

    public ReceiptListItemResult toListItem(ReceiptSessionEntity session, OffsetDateTime now) {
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

    public PreviewResult buildPreview(ReceiptSessionEntity session, OffsetDateTime now) {
        if (session.getObjectKey() == null || !isPreviewable(session.getOriginalContentType()) || !objectStorage.exists(session.getObjectKey())) {
            return null;
        }
        Duration ttl = Duration.ofMinutes(properties.getPreviewUrlTtlMinutes());
        OffsetDateTime expiresAt = now.plus(ttl);
        String token = jwtService.generateReceiptPreviewToken(session.getUser().getId(), session.getId(), ttl);
        String url = "/receipts/" + session.getId() + "/preview/content?token=" + token;
        return new PreviewResult(url, expiresAt, session.getOriginalContentType());
    }

    public boolean isPreviewable(String contentType) {
        String normalized = normalizeContentType(contentType);
        return "image/jpeg".equals(normalized) || "image/png".equals(normalized) || "application/pdf".equals(normalized);
    }

    public ReceiptProcessingJobEntity latestJob(UUID receiptId) {
        return receiptProcessingJobRepository.findAllByReceiptOrderByCreatedAtDesc(receiptId).stream().findFirst().orElse(null);
    }

    public ReceiptDraftResult toDraftResult(ReceiptDraftEntity draft) {
        List<DraftItemResult> items = readJson(draft.getItemsJson(), new TypeReference<List<DraftItemResult>>() {}, List.of());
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
                draft.getCategory() != null ? draft.getCategory().getId() : null,
                items,
                warnings,
                draft.getConfidenceScore(),
                toAuditResult(draft),
                versionOf(draft),
                draft.getUpdatedAt(),
                STATUS_READY_FOR_REVIEW.equals(draft.getReceipt().getReceiptStatus()));
    }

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

    public void applyAuditMetadata(ReceiptSessionEntity session, ReceiptProcessingJobEntity job, ProcessingAuditSnapshot snapshot) {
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

    public void applyAuditMetadata(ReceiptDraftEntity draft, ProcessingAuditSnapshot snapshot) {
        draft.setOcrProvider(trimToNull(snapshot.ocrProvider(), 80));
        draft.setOcrEngine(trimToNull(snapshot.ocrEngine(), 120));
        draft.setParserProvider(trimToNull(snapshot.parserProvider(), 80));
        draft.setParserModel(trimToNull(snapshot.parserModel(), 120));
        draft.setParserPromptVersion(trimToNull(snapshot.parserPromptVersion(), 40));
    }

    public ProcessingAuditResult toAuditResult(ReceiptSessionEntity session) {
        return toAuditResult(
                session.getOcrProvider(),
                session.getOcrEngine(),
                session.getParserProvider(),
                session.getParserModel(),
                session.getParserPromptVersion());
    }

    public ProcessingAuditResult toAuditResult(ReceiptProcessingJobEntity job) {
        return toAuditResult(
                job.getOcrProvider(),
                job.getOcrEngine(),
                job.getParserProvider(),
                job.getParserModel(),
                job.getParserPromptVersion());
    }

    public ProcessingAuditResult toAuditResult(ReceiptDraftEntity draft) {
        return toAuditResult(
                draft.getOcrProvider(),
                draft.getOcrEngine(),
                draft.getParserProvider(),
                draft.getParserModel(),
                draft.getParserPromptVersion());
    }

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
        return new ProcessingAuditResult(ocrProvider, ocrEngine, parserProvider, parserModel, parserPromptVersion);
    }

    public DraftSnapshot snapshotDraft(ReceiptDraftEntity draft) {
        return new DraftSnapshot(
                draft.getMerchantName(),
                draft.getPurchasedAt(),
                draft.getCurrency(),
                draft.getSubtotal(),
                draft.getTax(),
                draft.getTotal(),
                draft.getCategory() != null ? draft.getCategory().getId() : null,
                readDraftItems(draft));
    }

    public List<CorrectionEntry> buildCorrections(DraftSnapshot before, ReceiptDraftEntity after) {
        List<CorrectionEntry> corrections = new ArrayList<>();
        addCorrection(corrections, "merchantName", before.merchantName(), after.getMerchantName());
        addCorrection(corrections, "purchasedAt", before.purchasedAt(), after.getPurchasedAt());
        addCorrection(corrections, "currency", before.currency(), after.getCurrency());
        addCorrection(corrections, "subtotal", before.subtotal(), after.getSubtotal());
        addCorrection(corrections, "tax", before.tax(), after.getTax());
        addCorrection(corrections, "total", before.total(), after.getTotal());
        addCorrection(corrections, "categoryId", before.categoryId(), after.getCategory() != null ? after.getCategory().getId() : null);
        List<DraftItemResult> afterItems = readDraftItems(after);
        if (!Objects.equals(before.items(), afterItems)) {
            corrections.add(new CorrectionEntry("items", "replace", before.items(), afterItems));
        }
        return corrections;
    }

    public void recordDraftCorrections(ReceiptDraftEntity draft, DraftSnapshot before, long sourceVersion, OffsetDateTime createdAt) {
        List<CorrectionEntry> corrections = buildCorrections(before, draft);
        if (corrections.isEmpty()) {
            return;
        }
        ReceiptDraftCorrectionEntity correction = new ReceiptDraftCorrectionEntity();
        correction.setDraft(draft);
        correction.setReceipt(draft.getReceipt());
        correction.setUser(draft.getReceipt().getUser());
        correction.setSourceVersion(sourceVersion);
        correction.setTargetVersion(versionOf(draft));
        correction.setStatus("RECORDED");
        correction.setCorrectionsJson(writeJson(corrections));
        correction.setCreatedAt(createdAt);
        receiptDraftCorrectionRepository.save(correction);
    }

    private void addCorrection(List<CorrectionEntry> corrections, String field, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            corrections.add(new CorrectionEntry(field, "replace", before, after));
        }
    }

    public List<WarningResult> readWarnings(String warningsJson) {
        return readJson(warningsJson, new TypeReference<List<WarningResult>>() {}, List.of());
    }

    public List<DraftItemResult> readDraftItems(ReceiptDraftEntity draft) {
        return readJson(draft.getItemsJson(), new TypeReference<List<DraftItemResult>>() {}, List.of());
    }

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

    public String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to write JSON");
        }
    }

    public Long versionOf(ReceiptDraftEntity draft) {
        return draft.getVersion() == null ? 0L : draft.getVersion();
    }

    public void setStage(ReceiptSessionEntity session, ReceiptProcessingJobEntity job, String jobStatus, String stage, OffsetDateTime now) {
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
        receiptSessionRepository.save(session);
        receiptProcessingJobRepository.save(job);
    }

    public ReceiptDraftEntity upsertDraft(ReceiptSessionEntity session, OcrProcessingResult result, ProcessingAuditSnapshot auditSnapshot) {
        ReceiptDraftEntity draft = receiptDraftRepository.findByReceipt_Id(session.getId()).orElseGet(ReceiptDraftEntity::new);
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
        draft.setCurrency(result.currency() != null ? result.currency().toUpperCase(Locale.ROOT) : "JPY");
        draft.setSubtotal(result.subtotal());
        draft.setTax(result.tax());
        draft.setTotal(result.total());
        draft.setItemsJson(writeJson(result.items().stream()
                .map(item -> new DraftItemResult(item.name(), item.qty(), item.unitPrice(), item.amount()))
                .toList()));
        draft.setWarningsJson(writeJson(result.warnings().stream()
                .map(warning -> new WarningResult(warning.code(), warning.message()))
                .toList()));
        draft.setConfidenceScore(result.confidenceScore());
        applyAuditMetadata(draft, auditSnapshot);
        draft.setRawOcrTextRef(writeRawPayload(session, "ocr.txt", result.rawText()));
        draft.setRawAiOutputRef(writeRawPayload(session, "ai.json", result.rawLlmOutput()));
        draft.setUpdatedAt(now);
        return receiptDraftRepository.save(draft);
    }

    public String writeRawPayload(ReceiptSessionEntity session, String fileName, String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String key = objectStorage.buildRawPayloadKey(session.getUser().getId(), session.getId(), fileName);
        objectStorage.writeString(key, content);
        return key;
    }

    public OcrProcessingResult mergeResults(OcrProcessingResult ocrResult, ParsedReceiptResult parsedResult) {
        List<com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.WarningResult> warnings = new ArrayList<>();
        warnings.addAll(ocrResult.warnings());
        warnings.addAll(parsedResult.warnings());

        BigDecimal confidence = parsedResult.confidenceScore();
        if (confidence == null) {
            confidence = ocrResult.confidenceScore();
        } else if (ocrResult.confidenceScore() != null) {
            confidence = confidence.add(ocrResult.confidenceScore()).divide(new BigDecimal("2"), 4, RoundingMode.HALF_UP);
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

    public void markFailed(ReceiptSessionEntity session, ReceiptProcessingJobEntity job, String failedStage, String errorCode, String message) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        log.warn("Receipt OCR failed receiptId={} jobId={} stage={} errorCode={} message={}",
                session.getId(), job.getId(), failedStage, errorCode, message);
        metrics.recordFailure(failedStage, errorCode);
        session.setReceiptStatus(STATUS_FAILED);
        session.setProcessingStage(STAGE_ERROR);
        session.setErrorCode(errorCode);
        session.setErrorMessage(trimToNull(message, 500));
        session.setRetryable(isRetryableError(errorCode));
        session.setCompletedAt(now);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);
        receiptSessionRepository.save(session);

        job.setJobStatus(JOB_FAILED);
        job.setStage(failedStage == null ? STAGE_ERROR : failedStage);
        job.setErrorCode(errorCode);
        job.setErrorMessage(trimToNull(message, 500));
        job.setRetryable(isRetryableError(errorCode));
        job.setFinishedAt(now);
        job.setLastHeartbeatAt(now);
        job.setUpdatedAt(now);
        receiptProcessingJobRepository.save(job);
    }

    public boolean isRetryableError(String errorCode) {
        return ERROR_AWAITING_UPLOAD_TIMEOUT.equals(errorCode)
                || ERROR_QUEUED_TIMEOUT.equals(errorCode)
                || ERROR_OCR_REQUEST_FAILED.equals(errorCode)
                || ERROR_AI_REQUEST_FAILED.equals(errorCode)
                || ERROR_PROCESSING_TIMEOUT.equals(errorCode);
    }

    public String renderNote(String template, ReceiptDraftEntity draft) {
        String base = template == null || template.isBlank() ? "{merchant} / receipt OCR" : template;
        return base.replace("{merchant}", draft.getMerchantName() == null ? "receipt" : draft.getMerchantName());
    }

    public CategoryEntity resolveCategory(UUID userId, UUID categoryId, CategoryEntity fallback) {
        if (categoryId == null) {
            return fallback;
        }
        CategoryEntity category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new NotFoundException("Category not found"));
        if (!category.getUser().getId().equals(userId)) {
            throw new NotFoundException("Category not found");
        }
        return category;
    }

    public BigDecimal nonNegative(String field, BigDecimal value) {
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(field + " must be non-negative");
        }
        return value;
    }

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

    public String buildRequestHash(ConfirmDraftCommand command) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(writeJson(Map.of(
                    "accountId", command.accountId(),
                    "categoryId", command.categoryId(),
                    "noteTemplate", command.noteTemplate(),
                    "txnDateOverride", command.txnDateOverride(),
                    "expectedDraftVersion", command.expectedDraftVersion())).getBytes(StandardCharsets.UTF_8));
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

    public String encodeCursor(OffsetDateTime createdAt, UUID id) {
        String raw = CURSOR_TIME_FORMAT.format(createdAt) + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public Cursor decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|", 2);
            return new Cursor(OffsetDateTime.parse(parts[0], CURSOR_TIME_FORMAT), UUID.fromString(parts[1]));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid cursor");
        }
    }

    public record Cursor(OffsetDateTime createdAt, UUID id) {}

    public record DraftSnapshot(
            String merchantName,
            java.time.LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<DraftItemResult> items) {}

    public record ProcessingAuditSnapshot(
            String ocrProvider,
            String ocrEngine,
            String parserProvider,
            String parserModel,
            String parserPromptVersion) {}

    public record CorrectionEntry(String field, String changeType, Object before, Object after) {}
}
