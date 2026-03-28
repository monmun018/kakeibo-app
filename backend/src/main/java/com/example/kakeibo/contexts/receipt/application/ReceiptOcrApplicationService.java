package com.example.kakeibo.contexts.receipt.infrastructure.external;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.CONFIRM_STARTED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.CONFIRM_SUCCEEDED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.DRAFT_ACTIVE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.DRAFT_CONFIRMED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_AI_REQUEST_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_AWAITING_UPLOAD_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_NOT_READY;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_SAVE_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_EMPTY_FILE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_FILE_METADATA_MISMATCH;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_CONFLICT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_REQUIRED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_INVALID_FILE_TYPE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_OCR_REQUEST_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_PREVIEW_ACCESS_DENIED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_PROCESSING_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_QUEUED_TIMEOUT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_RETRY_NOT_ALLOWED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_UNEXPECTED_PROCESSING_FAILURE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_UPLOAD_SESSION_EXPIRED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_QUEUED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_RUNNING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.JOB_SUCCEEDED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_AI_DONE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_AI_PARSING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_DRAFT_READY;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_DRAFT_SAVING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_ERROR;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_FILE_ACCEPTED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_NORMALIZING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_OCR_DONE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_OCR_RUNNING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STAGE_QUEUED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_CONFIRMED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_FAILED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_PROCESSING;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.api.error.UnprocessableException;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.RecalculateBalanceCommand;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountRepository;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryRepository;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingException;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser.ParsedReceiptResult;
import com.example.kakeibo.contexts.receipt.infrastructure.messaging.ReceiptOcrJobQueuedEvent;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.OcrProcessingResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.StoredReceiptFile;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptObjectStorage;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptConfirmRequestEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptConfirmRequestRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptProcessingJobRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionRepository;
import com.example.kakeibo.contexts.reporting.application.MonthlyReportSnapshotApplicationService;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.OutboxEventRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionType;
import com.example.kakeibo.platform.security.JwtService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReceiptOcrApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptOcrApplicationService.class);
    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;
    private static final int IDEMPOTENCY_KEY_MAX = 120;
    private static final DateTimeFormatter CURSOR_TIME_FORMAT = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final ReceiptSessionRepository receiptSessionRepository;
    private final ReceiptProcessingJobRepository receiptProcessingJobRepository;
    private final ReceiptDraftRepository receiptDraftRepository;
    private final ReceiptConfirmRequestRepository receiptConfirmRequestRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final TransactionRepository transactionRepository;
    private final WalletAccountApplicationService walletAccountApplicationService;
    private final MonthlyReportSnapshotApplicationService monthlyReportSnapshotService;
    private final ReceiptObjectStorage objectStorage;
    private final ReceiptOcrProperties properties;
    private final OcrProcessor ocrProcessor;
    private final ReceiptTextParser receiptTextParser;
    private final ObjectMapper objectMapper;
    private final OutboxEventRepository outboxEventRepository;
    private final JwtService jwtService;

    public ReceiptOcrApplicationService(
            ReceiptSessionRepository receiptSessionRepository,
            ReceiptProcessingJobRepository receiptProcessingJobRepository,
            ReceiptDraftRepository receiptDraftRepository,
            ReceiptConfirmRequestRepository receiptConfirmRequestRepository,
            UserRepository userRepository,
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            TransactionRepository transactionRepository,
            WalletAccountApplicationService walletAccountApplicationService,
            MonthlyReportSnapshotApplicationService monthlyReportSnapshotService,
            ReceiptObjectStorage objectStorage,
            ReceiptOcrProperties properties,
            OcrProcessor ocrProcessor,
            ReceiptTextParser receiptTextParser,
            ObjectMapper objectMapper,
            OutboxEventRepository outboxEventRepository,
            JwtService jwtService) {
        this.receiptSessionRepository = receiptSessionRepository;
        this.receiptProcessingJobRepository = receiptProcessingJobRepository;
        this.receiptDraftRepository = receiptDraftRepository;
        this.receiptConfirmRequestRepository = receiptConfirmRequestRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.transactionRepository = transactionRepository;
        this.walletAccountApplicationService = walletAccountApplicationService;
        this.monthlyReportSnapshotService = monthlyReportSnapshotService;
        this.objectStorage = objectStorage;
        this.properties = properties;
        this.ocrProcessor = ocrProcessor;
        this.receiptTextParser = receiptTextParser;
        this.objectMapper = objectMapper;
        this.outboxEventRepository = outboxEventRepository;
        this.jwtService = jwtService;
    }

    @Transactional
    public RegisterUploadResult registerUpload(RegisterUploadCommand command) {
        validateDeclaredFile(command.contentType(), command.sizeBytes());
        UserEntity user = findUser(command.userId());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        ReceiptSessionEntity session = new ReceiptSessionEntity();
        session.setUser(user);
        session.setReceiptStatus(STATUS_AWAITING_UPLOAD);
        session.setProcessingStage(null);
        session.setOriginalFileName(trimToNull(command.fileName(), 200));
        session.setOriginalContentType(normalizeContentType(command.contentType()));
        session.setOriginalSizeBytes(command.sizeBytes());
        session.setRetryable(false);
        session.setRegistrationAt(now);
        session.setAwaitingUploadExpiresAt(now.plusMinutes(properties.getAwaitingUploadTtlMinutes()));
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session = receiptSessionRepository.save(session);

        return new RegisterUploadResult(
                session.getId(),
                session.getReceiptStatus(),
                new UploadInstructionResult("POST", "/receipts/" + session.getId() + "/binary", "multipart/form-data"),
                session.getAwaitingUploadExpiresAt());
    }

    @Transactional
    public UploadBinaryResult uploadBinary(UploadBinaryCommand command) {
        ReceiptSessionEntity session = receiptSessionRepository.findForUpdate(command.receiptId(), command.userId())
                .orElseThrow(() -> new NotFoundException("Receipt not found"));
        if (!STATUS_AWAITING_UPLOAD.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (session.getAwaitingUploadExpiresAt() != null && !now.isBefore(session.getAwaitingUploadExpiresAt())) {
            throw new ConflictException(ERROR_UPLOAD_SESSION_EXPIRED);
        }

        byte[] bytes = command.bytes();
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException(ERROR_EMPTY_FILE);
        }
        validateDeclaredFile(command.contentType(), bytes.length);

        String actualContentType = sniffContentType(bytes, command.fileName(), command.contentType());
        if (!normalizeFileName(command.fileName()).equals(normalizeFileName(session.getOriginalFileName()))
                || !normalizeContentType(actualContentType).equals(normalizeContentType(session.getOriginalContentType()))
                || bytes.length != session.getOriginalSizeBytes()) {
            throw new ConflictException(ERROR_FILE_METADATA_MISMATCH);
        }

        String objectKey = objectStorage.buildOriginalObjectKey(session.getUser().getId(), session.getId(), session.getOriginalFileName());
        objectStorage.write(objectKey, bytes);

        session.setObjectKey(objectKey);
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setProcessingStage(STAGE_QUEUED);
        session.setUploadedAt(now);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);
        session.setErrorCode(null);
        session.setErrorMessage(null);
        session.setRetryable(false);

        int nextAttempt = Optional.ofNullable(receiptProcessingJobRepository.findMaxAttemptNo(session.getId())).orElse(0) + 1;
        ReceiptProcessingJobEntity job = new ReceiptProcessingJobEntity();
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setStage(STAGE_QUEUED);
        job.setAttemptNo(nextAttempt);
        job.setStageAttempt(1);
        job.setRetryable(false);
        job.setQueuedAt(now);
        job.setLastHeartbeatAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        receiptProcessingJobRepository.save(job);
        receiptSessionRepository.save(session);
        persistOutbox(job, session, now);

        return new UploadBinaryResult(session.getId(), session.getReceiptStatus(), session.getProcessingStage(), session.getUploadedAt());
    }

    @Transactional
    public RetryReceiptResult retryReceipt(RetryReceiptCommand command) {
        ReceiptSessionEntity session = receiptSessionRepository.findForUpdate(command.receiptId(), command.userId())
                .orElseThrow(() -> new NotFoundException("Receipt not found"));
        List<ReceiptProcessingJobEntity> activeJobs = receiptProcessingJobRepository.findActiveByReceiptId(session.getId());
        if (!activeJobs.isEmpty()) {
            ReceiptProcessingJobEntity active = activeJobs.get(0);
            return new RetryReceiptResult(session.getId(), STATUS_PROCESSING, STAGE_QUEUED, active.getId(), active.getAttemptNo());
        }
        if (!STATUS_FAILED.equals(session.getReceiptStatus()) || !session.isRetryable() || session.getObjectKey() == null) {
            throw new ConflictException(ERROR_RETRY_NOT_ALLOWED);
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setProcessingStage(STAGE_QUEUED);
        session.setErrorCode(null);
        session.setErrorMessage(null);
        session.setRetryable(false);
        session.setCompletedAt(null);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);

        int nextAttempt = Optional.ofNullable(receiptProcessingJobRepository.findMaxAttemptNo(session.getId())).orElse(0) + 1;
        ReceiptProcessingJobEntity job = new ReceiptProcessingJobEntity();
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setStage(STAGE_QUEUED);
        job.setAttemptNo(nextAttempt);
        job.setStageAttempt(1);
        job.setRetryable(false);
        job.setQueuedAt(now);
        job.setLastHeartbeatAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        receiptProcessingJobRepository.save(job);
        receiptSessionRepository.save(session);
        persistOutbox(job, session, now);
        return new RetryReceiptResult(session.getId(), session.getReceiptStatus(), session.getProcessingStage(), job.getId(), job.getAttemptNo());
    }

    @Transactional(readOnly = true)
    public ListReceiptsResult listReceipts(ListReceiptsQuery query) {
        int limit = query.limit() == null ? DEFAULT_LIMIT : Math.min(Math.max(query.limit(), 1), MAX_LIMIT);
        Cursor cursor = decodeCursor(query.cursor());
        List<ReceiptSessionEntity> rows = receiptSessionRepository.findListPage(
                query.userId(),
                query.status(),
                cursor != null ? cursor.createdAt() : null,
                cursor != null ? cursor.id() : null,
                limit + 1);
        String nextCursor = null;
        if (rows.size() > limit) {
            ReceiptSessionEntity tail = rows.get(limit - 1);
            nextCursor = encodeCursor(tail.getCreatedAt(), tail.getId());
            rows = rows.subList(0, limit);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<ReceiptListItemResult> items = rows.stream()
                .map(session -> toListItem(session, now))
                .toList();
        return new ListReceiptsResult(items, nextCursor);
    }

    @Transactional(readOnly = true)
    public ReceiptDetailResult getReceipt(GetReceiptQuery query) {
        ReceiptSessionEntity session = receiptSessionRepository.findByIdAndUser_Id(query.receiptId(), query.userId())
                .orElseThrow(() -> new NotFoundException("Receipt not found"));
        ReceiptProcessingJobEntity latestJob = latestJob(session.getId());
        ReceiptDraftEntity draft = receiptDraftRepository.findByReceiptIdWithReceipt(session.getId()).orElse(null);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        PreviewResult preview = buildPreview(session, now);
        ErrorResult error = session.getErrorCode() == null ? null : new ErrorResult(session.getErrorCode(), session.getErrorMessage());
        DraftSummaryResult draftSummary = draft == null ? null : new DraftSummaryResult(
                draft.getId(),
                draft.getMerchantName(),
                draft.getTotal(),
                draft.getCurrency(),
                draft.getUpdatedAt());
        List<WarningResult> warnings = draft == null ? List.of() : readWarnings(draft.getWarningsJson());
        return new ReceiptDetailResult(
                session.getId(),
                session.getReceiptStatus(),
                session.getProcessingStage(),
                session.getUploadedAt(),
                new FileInfoResult(session.getOriginalFileName(), session.getOriginalContentType(), session.getOriginalSizeBytes()),
                preview,
                warnings,
                error,
                draftSummary,
                session.getConfirmedTransactionId(),
                session.isRetryable(),
                latestJob == null ? null : new JobInfoResult(
                        latestJob.getId(),
                        latestJob.getJobStatus(),
                        latestJob.getStage(),
                        latestJob.getAttemptNo(),
                        latestJob.getErrorCode(),
                        latestJob.getErrorMessage(),
                        latestJob.getStartedAt(),
                        latestJob.getFinishedAt()));
    }

    @Transactional(readOnly = true)
    public ReceiptDraftResult getDraft(GetDraftQuery query) {
        ReceiptSessionEntity session = receiptSessionRepository.findByIdAndUser_Id(query.receiptId(), query.userId())
                .orElseThrow(() -> new NotFoundException("Receipt not found"));
        if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus()) && !STATUS_CONFIRMED.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_DRAFT_NOT_READY);
        }
        ReceiptDraftEntity draft = receiptDraftRepository.findByReceipt_Id(session.getId())
                .orElseThrow(() -> new NotFoundException("Draft not found"));
        return toDraftResult(draft);
    }

    @Transactional(readOnly = true)
    public PreviewResult getPreview(GetPreviewQuery query) {
        ReceiptSessionEntity session = receiptSessionRepository.findByIdAndUser_Id(query.receiptId(), query.userId())
                .orElseThrow(() -> new NotFoundException("Receipt not found"));
        PreviewResult preview = buildPreview(session, OffsetDateTime.now(ZoneOffset.UTC));
        if (preview == null) {
            throw new ConflictException(ERROR_PREVIEW_ACCESS_DENIED);
        }
        return preview;
    }

    @Transactional(readOnly = true)
    public PreviewContentResult loadPreviewContent(UUID receiptId, String previewToken) {
        Claims claims = jwtService.parseReceiptPreviewClaims(previewToken);
        UUID userId = UUID.fromString(claims.getSubject());
        UUID tokenReceiptId = UUID.fromString(claims.get("rid", String.class));
        if (!receiptId.equals(tokenReceiptId)) {
            throw new IllegalArgumentException(ERROR_PREVIEW_ACCESS_DENIED);
        }
        ReceiptSessionEntity session = receiptSessionRepository.findByIdAndUser_Id(receiptId, userId)
                .orElseThrow(() -> new NotFoundException("Receipt not found"));
        if (session.getObjectKey() == null || !objectStorage.exists(session.getObjectKey())) {
            throw new NotFoundException("Preview not found");
        }
        return new PreviewContentResult(objectStorage.read(session.getObjectKey()), session.getOriginalContentType(), session.getOriginalFileName());
    }

    @Transactional
    public ReceiptDraftResult updateDraft(UpdateDraftCommand command) {
        ReceiptDraftEntity draft = receiptDraftRepository.findForUpdate(command.draftId(), command.userId())
                .orElseThrow(() -> new NotFoundException("Draft not found"));
        ReceiptSessionEntity session = draft.getReceipt();
        if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        if (!versionOf(draft).equals(command.expectedVersion())) {
            throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
        }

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
            CategoryEntity category = categoryRepository.findById(command.categoryId())
                    .orElseThrow(() -> new NotFoundException("Category not found"));
            if (!category.getUser().getId().equals(command.userId())) {
                throw new NotFoundException("Category not found");
            }
            draft.setCategory(category);
        }
        if (command.items() != null) {
            draft.setItemsJson(writeJson(command.items()));
        }
        draft.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        draft = receiptDraftRepository.save(draft);
        session.setMerchantPreview(draft.getMerchantName());
        session.setTotalPreview(draft.getTotal());
        session.setCurrencyPreview(draft.getCurrency());
        session.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        receiptSessionRepository.save(session);
        return toDraftResult(draft);
    }

    @Transactional
    public ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command) {
        String idempotencyKey = normalizeIdempotencyKey(command.idempotencyKey());
        String requestHash = buildRequestHash(command);

        Optional<ReceiptConfirmRequestEntity> existing = receiptConfirmRequestRepository.findForUpdate(command.userId(), idempotencyKey);
        if (existing.isPresent()) {
            ReceiptConfirmRequestEntity request = existing.get();
            if (!requestHash.equals(request.getRequestHash())) {
                throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
            }
            if (CONFIRM_SUCCEEDED.equals(request.getStatus()) && request.getResponseJson() != null) {
                return readJson(request.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
            }
        }

        ReceiptDraftEntity draft = receiptDraftRepository.findForUpdate(command.draftId(), command.userId())
                .orElseThrow(() -> new NotFoundException("Draft not found"));
        ReceiptSessionEntity session = draft.getReceipt();
        if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        if (!versionOf(draft).equals(command.expectedDraftVersion())) {
            throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
        }

        ReceiptConfirmRequestEntity confirmRequest = existing.orElseGet(() -> {
            ReceiptConfirmRequestEntity created = new ReceiptConfirmRequestEntity();
            created.setDraft(draft);
            created.setReceipt(session);
            created.setUser(session.getUser());
            created.setIdempotencyKey(idempotencyKey);
            created.setRequestHash(requestHash);
            created.setStatus(CONFIRM_STARTED);
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            try {
                return receiptConfirmRequestRepository.save(created);
            } catch (DataIntegrityViolationException ex) {
                return receiptConfirmRequestRepository.findForUpdate(command.userId(), idempotencyKey)
                        .orElseThrow(() -> ex);
            }
        });

        if (!requestHash.equals(confirmRequest.getRequestHash())) {
            throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
        }
        if (CONFIRM_SUCCEEDED.equals(confirmRequest.getStatus()) && confirmRequest.getResponseJson() != null) {
            return readJson(confirmRequest.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
        }
        if (session.getConfirmedTransactionId() != null) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }

        AccountEntity account = accountRepository.findById(command.accountId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        if (!account.getUser().getId().equals(command.userId())) {
            throw new NotFoundException("Account not found");
        }
        CategoryEntity category = resolveCategory(command.userId(), command.categoryId(), draft.getCategory());
        if (draft.getTotal() == null || draft.getTotal().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Draft total must be greater than zero before confirm");
        }

        BigDecimal finalAmount = draft.getTotal().abs();
        TransactionType transactionType = TransactionType.INCOME;
        if (category == null || !"INCOME".equalsIgnoreCase(category.getType())) {
            finalAmount = finalAmount.negate();
            transactionType = TransactionType.EXPENSE;
        }

        LocalDate txnDate = command.txnDateOverride() != null
                ? command.txnDateOverride()
                : draft.getPurchasedAt() != null ? draft.getPurchasedAt() : LocalDate.now(ZoneOffset.UTC);
        String note = renderNote(command.noteTemplate(), draft);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        TransactionEntity transaction = new TransactionEntity();
        transaction.setUser(session.getUser());
        transaction.setAccount(account);
        transaction.setCategory(category);
        transaction.setType(transactionType.name());
        transaction.setAmount(finalAmount);
        transaction.setCurrency(account.getCurrency().toUpperCase(Locale.ROOT));
        transaction.setTxnDate(txnDate);
        transaction.setNote(note);
        transaction.setCreatedAt(now);
        transaction.setUpdatedAt(now);

        TransactionEntity saved = transactionRepository.save(transaction);
        session.setReceiptStatus(STATUS_CONFIRMED);
        session.setConfirmedAt(now);
        session.setConfirmedTransactionId(saved.getId());
        session.setUpdatedAt(now);
        receiptSessionRepository.save(session);

        draft.setDraftStatus(DRAFT_CONFIRMED);
        draft.setUpdatedAt(now);
        receiptDraftRepository.save(draft);

        walletAccountApplicationService.recalculateBalance(new RecalculateBalanceCommand(account.getId()));
        monthlyReportSnapshotService.rebuildMonth(command.userId(), txnDate);

        ReceiptConfirmResult response = new ReceiptConfirmResult(draft.getId(), saved.getId(), session.getId(), STATUS_CONFIRMED);
        confirmRequest.setStatus(CONFIRM_SUCCEEDED);
        confirmRequest.setTransactionId(saved.getId());
        confirmRequest.setResponseJson(writeJson(response));
        confirmRequest.setUpdatedAt(now);
        receiptConfirmRequestRepository.save(confirmRequest);
        return response;
    }

    @Transactional(noRollbackFor = UnprocessableException.class)
    public void processQueuedJob(UUID jobId) {
        ReceiptProcessingJobEntity job = receiptProcessingJobRepository.findForUpdate(jobId).orElse(null);
        if (job == null) {
            return;
        }
        if (!JOB_QUEUED.equals(job.getJobStatus()) && !JOB_RUNNING.equals(job.getJobStatus())) {
            return;
        }
        ReceiptSessionEntity session = job.getReceipt();
        if (!STATUS_PROCESSING.equals(session.getReceiptStatus()) || session.getObjectKey() == null || !objectStorage.exists(session.getObjectKey())) {
            markFailed(session, job, STAGE_ERROR, ERROR_UNEXPECTED_PROCESSING_FAILURE, "Receipt is not ready for processing");
            return;
        }

        try {
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            session.setProcessingStartedAt(session.getProcessingStartedAt() == null ? now : session.getProcessingStartedAt());
            setStage(session, job, JOB_RUNNING, STAGE_NORMALIZING, now);

            setStage(session, job, JOB_RUNNING, STAGE_OCR_RUNNING, OffsetDateTime.now(ZoneOffset.UTC));
            OcrProcessingResult ocrResult = ocrProcessor.process(List.of(
                    new StoredReceiptFile(session.getOriginalFileName(), session.getOriginalContentType(), session.getObjectKey())));
            setStage(session, job, JOB_RUNNING, STAGE_OCR_DONE, OffsetDateTime.now(ZoneOffset.UTC));

            setStage(session, job, JOB_RUNNING, STAGE_AI_PARSING, OffsetDateTime.now(ZoneOffset.UTC));
            ParsedReceiptResult parsedResult = receiptTextParser.parse(ocrResult.rawText(), ocrResult.confidenceScore());
            OcrProcessingResult mergedResult = mergeResults(ocrResult, parsedResult);
            setStage(session, job, JOB_RUNNING, STAGE_AI_DONE, OffsetDateTime.now(ZoneOffset.UTC));

            setStage(session, job, JOB_RUNNING, STAGE_DRAFT_SAVING, OffsetDateTime.now(ZoneOffset.UTC));
            ReceiptDraftEntity draft = upsertDraft(session, mergedResult);

            OffsetDateTime completedAt = OffsetDateTime.now(ZoneOffset.UTC);
            session.setReceiptStatus(STATUS_READY_FOR_REVIEW);
            session.setProcessingStage(STAGE_DRAFT_READY);
            session.setMerchantPreview(draft.getMerchantName());
            session.setTotalPreview(draft.getTotal());
            session.setCurrencyPreview(draft.getCurrency());
            session.setRetryable(false);
            session.setErrorCode(null);
            session.setErrorMessage(null);
            session.setCompletedAt(completedAt);
            session.setLastStageUpdatedAt(completedAt);
            session.setUpdatedAt(completedAt);
            receiptSessionRepository.save(session);

            job.setJobStatus(JOB_SUCCEEDED);
            job.setStage(STAGE_DRAFT_READY);
            job.setRetryable(false);
            job.setErrorCode(null);
            job.setErrorMessage(null);
            job.setFinishedAt(completedAt);
            job.setLastHeartbeatAt(completedAt);
            job.setUpdatedAt(completedAt);
            receiptProcessingJobRepository.save(job);
        } catch (ReceiptProcessingException ex) {
            markFailed(session, job, ex.getStage(), ex.getErrorCode(), ex.getMessage());
        } catch (UnprocessableException ex) {
            String stage = job.getStage() == null ? STAGE_ERROR : job.getStage();
            String errorCode = STAGE_AI_PARSING.equals(stage) || STAGE_AI_DONE.equals(stage) ? ERROR_AI_REQUEST_FAILED : ERROR_OCR_REQUEST_FAILED;
            markFailed(session, job, STAGE_ERROR, errorCode, ex.getMessage());
        } catch (Exception ex) {
            markFailed(session, job, STAGE_ERROR, ERROR_UNEXPECTED_PROCESSING_FAILURE, "Processing failed");
        }
    }

    @Transactional
    public int cleanupRawPayloads(OffsetDateTime cutoff) {
        List<ReceiptDraftEntity> drafts = receiptDraftRepository.findWithRawPayloadsBefore(cutoff);
        for (ReceiptDraftEntity draft : drafts) {
            objectStorage.delete(draft.getRawOcrTextRef());
            objectStorage.delete(draft.getRawAiOutputRef());
            draft.setRawOcrTextRef(null);
            draft.setRawAiOutputRef(null);
            draft.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
        receiptDraftRepository.saveAll(drafts);
        return drafts.size();
    }

    @Transactional
    public int failTimedOutJobs() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        int total = 0;
        List<ReceiptSessionEntity> expiredUploads = receiptSessionRepository.findExpiredAwaitingUpload(now);
        for (ReceiptSessionEntity session : expiredUploads) {
            if (!STATUS_AWAITING_UPLOAD.equals(session.getReceiptStatus())) {
                continue;
            }
            session.setReceiptStatus(STATUS_FAILED);
            session.setProcessingStage(STAGE_ERROR);
            session.setRetryable(true);
            session.setErrorCode(ERROR_AWAITING_UPLOAD_TIMEOUT);
            session.setErrorMessage("Upload session expired");
            session.setCompletedAt(now);
            session.setLastStageUpdatedAt(now);
            session.setUpdatedAt(now);
            total++;
        }
        receiptSessionRepository.saveAll(expiredUploads);

        List<ReceiptProcessingJobEntity> queuedTimedOut = receiptProcessingJobRepository.findQueuedTimedOut(
                now.minusMinutes(properties.getQueuedTimeoutMinutes()));
        for (ReceiptProcessingJobEntity job : queuedTimedOut) {
            markFailed(job.getReceipt(), job, STAGE_ERROR, ERROR_QUEUED_TIMEOUT, "Queued job timed out");
            total++;
        }

        List<ReceiptProcessingJobEntity> runningTimedOut = receiptProcessingJobRepository.findRunningTimedOut(
                now.minusMinutes(properties.getProcessingTimeoutMinutes()));
        for (ReceiptProcessingJobEntity job : runningTimedOut) {
            markFailed(job.getReceipt(), job, STAGE_ERROR, ERROR_PROCESSING_TIMEOUT, "Processing timed out");
            total++;
        }
        return total;
    }

    public record RegisterUploadCommand(UUID userId, String fileName, String contentType, long sizeBytes) {}
    public record RegisterUploadResult(UUID receiptId, String receiptStatus, UploadInstructionResult upload, OffsetDateTime expiresAt) {}
    public record UploadInstructionResult(String method, String url, String contentType) {}
    public record UploadBinaryCommand(UUID userId, UUID receiptId, String fileName, String contentType, byte[] bytes) {}
    public record UploadBinaryResult(UUID receiptId, String receiptStatus, String processingStage, OffsetDateTime uploadedAt) {}
    public record RetryReceiptCommand(UUID userId, UUID receiptId) {}
    public record RetryReceiptResult(UUID receiptId, String receiptStatus, String processingStage, UUID jobId, int attemptNo) {}
    public record ListReceiptsQuery(UUID userId, String status, String cursor, Integer limit) {}
    public record ListReceiptsResult(List<ReceiptListItemResult> items, String nextCursor) {}
    public record ReceiptListItemResult(
            UUID receiptId,
            OffsetDateTime uploadedAt,
            String receiptStatus,
            String merchantPreview,
            BigDecimal totalPreview,
            String currencyPreview,
            String previewUrl,
            OffsetDateTime previewUrlExpiresAt,
            boolean retryable) {}
    public record GetReceiptQuery(UUID userId, UUID receiptId) {}
    public record ReceiptDetailResult(
            UUID receiptId,
            String receiptStatus,
            String processingStage,
            OffsetDateTime uploadedAt,
            FileInfoResult file,
            PreviewResult preview,
            List<WarningResult> warnings,
            ErrorResult error,
            DraftSummaryResult draftSummary,
            UUID confirmedTransactionId,
            boolean retryable,
            JobInfoResult latestJob) {}
    public record FileInfoResult(String fileName, String contentType, long sizeBytes) {}
    public record PreviewResult(String url, OffsetDateTime expiresAt, String contentType) {}
    public record WarningResult(String code, String message) {}
    public record ErrorResult(String code, String message) {}
    public record DraftSummaryResult(UUID draftId, String merchantName, BigDecimal total, String currency, OffsetDateTime updatedAt) {}
    public record JobInfoResult(
            UUID jobId,
            String jobStatus,
            String stage,
            int attemptNo,
            String errorCode,
            String errorMessage,
            OffsetDateTime startedAt,
            OffsetDateTime finishedAt) {}
    public record GetDraftQuery(UUID userId, UUID receiptId) {}
    public record ReceiptDraftResult(
            UUID draftId,
            UUID receiptId,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<DraftItemResult> items,
            List<WarningResult> warnings,
            BigDecimal confidenceScore,
            long version,
            OffsetDateTime updatedAt,
            boolean editable) {}
    public record DraftItemResult(String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}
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
            List<DraftItemResult> items) {}
    public record ConfirmDraftCommand(
            UUID userId,
            UUID draftId,
            String idempotencyKey,
            Long expectedDraftVersion,
            UUID accountId,
            UUID categoryId,
            String noteTemplate,
            LocalDate txnDateOverride) {}
    public record ReceiptConfirmResult(UUID draftId, UUID transactionId, UUID receiptId, String receiptStatus) {}
    public record GetPreviewQuery(UUID userId, UUID receiptId) {}
    public record PreviewContentResult(byte[] bytes, String contentType, String fileName) {}

    private UserEntity findUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    private void validateDeclaredFile(String contentType, long sizeBytes) {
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

    private String sniffContentType(byte[] bytes, String fileName, String fallback) {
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

    private void persistOutbox(ReceiptProcessingJobEntity job, ReceiptSessionEntity session, OffsetDateTime now) {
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

    private ReceiptListItemResult toListItem(ReceiptSessionEntity session, OffsetDateTime now) {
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

    private PreviewResult buildPreview(ReceiptSessionEntity session, OffsetDateTime now) {
        if (session.getObjectKey() == null || !isPreviewable(session.getOriginalContentType()) || !objectStorage.exists(session.getObjectKey())) {
            return null;
        }
        Duration ttl = Duration.ofMinutes(properties.getPreviewUrlTtlMinutes());
        OffsetDateTime expiresAt = now.plus(ttl);
        String token = jwtService.generateReceiptPreviewToken(session.getUser().getId(), session.getId(), ttl);
        String url = "/receipts/" + session.getId() + "/preview/content?token=" + token;
        return new PreviewResult(url, expiresAt, session.getOriginalContentType());
    }

    private boolean isPreviewable(String contentType) {
        String normalized = normalizeContentType(contentType);
        return "image/jpeg".equals(normalized) || "image/png".equals(normalized) || "application/pdf".equals(normalized);
    }

    private ReceiptProcessingJobEntity latestJob(UUID receiptId) {
        return receiptProcessingJobRepository.findAllByReceiptOrderByCreatedAtDesc(receiptId).stream().findFirst().orElse(null);
    }

    private ReceiptDraftResult toDraftResult(ReceiptDraftEntity draft) {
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
                versionOf(draft),
                draft.getUpdatedAt(),
                STATUS_READY_FOR_REVIEW.equals(draft.getReceipt().getReceiptStatus()));
    }

    private List<WarningResult> readWarnings(String warningsJson) {
        return readJson(warningsJson, new TypeReference<List<WarningResult>>() {}, List.of());
    }

    private <T> T readJson(String json, TypeReference<T> type, T fallback) {
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to write JSON");
        }
    }

    private Long versionOf(ReceiptDraftEntity draft) {
        return draft.getVersion() == null ? 0L : draft.getVersion();
    }

    private void setStage(ReceiptSessionEntity session, ReceiptProcessingJobEntity job, String jobStatus, String stage, OffsetDateTime now) {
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

    private ReceiptDraftEntity upsertDraft(ReceiptSessionEntity session, OcrProcessingResult result) {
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
        draft.setRawOcrTextRef(writeRawPayload(session, "ocr.txt", result.rawText()));
        draft.setRawAiOutputRef(writeRawPayload(session, "ai.json", result.rawLlmOutput()));
        draft.setUpdatedAt(now);
        return receiptDraftRepository.save(draft);
    }

    private String writeRawPayload(ReceiptSessionEntity session, String fileName, String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String key = objectStorage.buildRawPayloadKey(session.getUser().getId(), session.getId(), fileName);
        objectStorage.writeString(key, content);
        return key;
    }

    private OcrProcessingResult mergeResults(OcrProcessingResult ocrResult, ParsedReceiptResult parsedResult) {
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

    private void markFailed(ReceiptSessionEntity session, ReceiptProcessingJobEntity job, String failedStage, String errorCode, String message) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        log.warn("Receipt OCR v2 failed receiptId={} jobId={} stage={} errorCode={} message={}",
                session.getId(), job.getId(), failedStage, errorCode, message);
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

    private boolean isRetryableError(String errorCode) {
        return ERROR_AWAITING_UPLOAD_TIMEOUT.equals(errorCode)
                || ERROR_QUEUED_TIMEOUT.equals(errorCode)
                || ERROR_OCR_REQUEST_FAILED.equals(errorCode)
                || ERROR_AI_REQUEST_FAILED.equals(errorCode)
                || ERROR_PROCESSING_TIMEOUT.equals(errorCode);
    }

    private String renderNote(String template, ReceiptDraftEntity draft) {
        String base = template == null || template.isBlank() ? "{merchant} / receipt OCR" : template;
        return base.replace("{merchant}", draft.getMerchantName() == null ? "receipt" : draft.getMerchantName());
    }

    private CategoryEntity resolveCategory(UUID userId, UUID categoryId, CategoryEntity fallback) {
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

    private BigDecimal nonNegative(String field, BigDecimal value) {
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(field + " must be non-negative");
        }
        return value;
    }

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

    private String buildRequestHash(ConfirmDraftCommand command) {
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

    private String encodeCursor(OffsetDateTime createdAt, UUID id) {
        String raw = CURSOR_TIME_FORMAT.format(createdAt) + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private Cursor decodeCursor(String cursor) {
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

    private record Cursor(OffsetDateTime createdAt, UUID id) {}
}
