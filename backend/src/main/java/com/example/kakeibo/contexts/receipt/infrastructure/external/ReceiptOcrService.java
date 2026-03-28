package com.example.kakeibo.contexts.receipt.infrastructure.external;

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
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.AcceptedResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ConfirmDraftCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.CreateReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.DraftItemInput;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.DraftItemResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.DraftWarningResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.FeedbackCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.GetDraftQuery;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.GetReceiptQuery;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.JobSummaryResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ProcessReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptBinaryUpload;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptConfirmResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptCreatedResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptFileSpec;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptFileUploadResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptProcessQueuedResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptStatusResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.UpdateDraftCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.UploadFileCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.UploadTargetResult;
import com.example.kakeibo.contexts.receipt.application.port.ReceiptWorkflowPort;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingException;
import com.example.kakeibo.contexts.receipt.infrastructure.ReceiptProcessingProgress;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser;
import com.example.kakeibo.contexts.receipt.infrastructure.llm.ReceiptTextParser.ParsedReceiptResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.OcrProcessingResult;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.StoredReceiptFile;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptObjectStorage;
import com.example.kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.DraftConfirmRequestEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.DraftConfirmRequestRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptFeedbackEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptFeedbackRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptParseJobEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptParseJobRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptRepository;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.TransactionDraftEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.TransactionDraftRepository;
import com.example.kakeibo.contexts.reporting.application.MonthlyReportSnapshotApplicationService;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionEntity;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionRepository;
import com.example.kakeibo.contexts.transactions.infrastructure.persistence.TransactionType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class ReceiptOcrService implements ReceiptWorkflowPort {

    private static final Logger log = LoggerFactory.getLogger(ReceiptOcrService.class);

    private static final String RECEIPT_UPLOADED = "UPLOADED";
    private static final String RECEIPT_PROCESSING = "PROCESSING";
    private static final String RECEIPT_READY = "READY";
    private static final String RECEIPT_FAILED = "FAILED";

    private static final String JOB_QUEUED = "QUEUED";
    private static final String JOB_RUNNING = "RUNNING";
    private static final String JOB_OCR_DONE = "OCR_DONE";
    private static final String JOB_LLM_DONE = "LLM_DONE";
    private static final String JOB_SUCCEEDED = "SUCCEEDED";
    private static final String JOB_FAILED = "FAILED";

    private static final String CONFIRM_PROCESSING = "PROCESSING";
    private static final String CONFIRM_SUCCEEDED = "SUCCEEDED";

    private final ReceiptRepository receiptRepository;
    private final ReceiptParseJobRepository receiptParseJobRepository;
    private final TransactionDraftRepository transactionDraftRepository;
    private final DraftConfirmRequestRepository draftConfirmRequestRepository;
    private final ReceiptFeedbackRepository receiptFeedbackRepository;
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
    private final ReceiptDraftMapper receiptDraftMapper;
    private final ReceiptMaintenanceSupport receiptMaintenanceSupport;
    private final ObjectProvider<ReceiptOcrService> selfProvider;

    public ReceiptOcrService(
            ReceiptRepository receiptRepository,
            ReceiptParseJobRepository receiptParseJobRepository,
            TransactionDraftRepository transactionDraftRepository,
            DraftConfirmRequestRepository draftConfirmRequestRepository,
            ReceiptFeedbackRepository receiptFeedbackRepository,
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
            ReceiptDraftMapper receiptDraftMapper,
            ReceiptMaintenanceSupport receiptMaintenanceSupport,
            ObjectProvider<ReceiptOcrService> selfProvider) {
        this.receiptRepository = receiptRepository;
        this.receiptParseJobRepository = receiptParseJobRepository;
        this.transactionDraftRepository = transactionDraftRepository;
        this.draftConfirmRequestRepository = draftConfirmRequestRepository;
        this.receiptFeedbackRepository = receiptFeedbackRepository;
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
        this.receiptDraftMapper = receiptDraftMapper;
        this.receiptMaintenanceSupport = receiptMaintenanceSupport;
        this.selfProvider = selfProvider;
    }

    @Override
    @Transactional
    public ReceiptCreatedResult createReceipt(CreateReceiptCommand command) {
        if (command.files().size() > properties.getMaxFilesPerReceipt()) {
            throw new IllegalArgumentException("Too many files. Max is " + properties.getMaxFilesPerReceipt());
        }

        UserEntity user = userRepository.findById(command.userId()).orElseThrow(() -> new NotFoundException("User not found"));
        OffsetDateTime now = OffsetDateTime.now();

        ReceiptEntity receipt = new ReceiptEntity();
        receipt.setUser(user);
        receipt.setStatus(RECEIPT_UPLOADED);
        receipt.setUploadedFilesJson("[]");
        receipt.setCreatedAt(now);
        receipt.setUpdatedAt(now);
        receipt = receiptRepository.save(receipt);

        List<ReceiptDraftMapper.StoredFileMeta> files = new ArrayList<>();
        List<UploadTargetResult> uploads = new ArrayList<>();
        int index = 1;
        for (ReceiptFileSpec file : command.files()) {
            validateCreateFile(file.contentType(), file.sizeBytes());
            String fileId = "f" + index++;
            String objectKey = objectStorage.buildObjectKey(user.getId(), receipt.getId(), fileId, file.fileName());
            files.add(new ReceiptDraftMapper.StoredFileMeta(
                    fileId,
                    file.fileName(),
                    file.contentType(),
                    file.sizeBytes(),
                    objectKey,
                    "PENDING",
                    null));
            uploads.add(new UploadTargetResult(fileId, file.fileName(), objectKey, "/receipts/" + receipt.getId() + "/files/" + fileId));
        }
        receipt.setUploadedFilesJson(receiptDraftMapper.writeJson(files));
        receipt.setUpdatedAt(now);
        receiptRepository.save(receipt);

        return new ReceiptCreatedResult(receipt.getId(), receipt.getStatus(), uploads);
    }

    @Override
    @Transactional
    public ReceiptFileUploadResult uploadFile(UploadFileCommand command) {
        ReceiptEntity receipt = findReceiptOwned(command.userId(), command.receiptId());
        List<ReceiptDraftMapper.StoredFileMeta> files = receiptDraftMapper.readFileMeta(receipt.getUploadedFilesJson());
        ReceiptDraftMapper.StoredFileMeta target = files.stream()
                .filter(it -> it.fileId().equals(command.fileId()))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Upload target not found"));
        ReceiptBinaryUpload file = command.file();
        long fileSize = file.bytes() != null ? file.bytes().length : 0;
        if (fileSize <= 0) {
            throw new IllegalArgumentException("Uploaded file is empty");
        }
        if (fileSize > properties.getMaxFileSizeBytes()) {
            throw new IllegalArgumentException("File exceeds max size");
        }
        String contentType = file.contentType() != null ? file.contentType() : target.contentType();
        validateContentType(contentType);

        objectStorage.write(target.objectKey(), file.bytes());
        log.info(
                "Stored receipt upload receiptId={} fileId={} fileName={} contentType={} sizeBytes={} objectKey={}",
                command.receiptId(),
                command.fileId(),
                target.fileName(),
                contentType,
                fileSize,
                target.objectKey());

        List<ReceiptDraftMapper.StoredFileMeta> updated = files.stream()
                .map(it -> it.fileId().equals(command.fileId())
                        ? new ReceiptDraftMapper.StoredFileMeta(it.fileId(), it.fileName(), contentType, fileSize, it.objectKey(), "UPLOADED", OffsetDateTime.now())
                        : it)
                .toList();
        receipt.setUploadedFilesJson(receiptDraftMapper.writeJson(updated));
        receipt.setUpdatedAt(OffsetDateTime.now());
        receiptRepository.save(receipt);
        return new ReceiptFileUploadResult(receipt.getId(), command.fileId(), "UPLOADED");
    }

    @Override
    @Transactional
    public ReceiptProcessQueuedResult processReceipt(ProcessReceiptCommand command) {
        ReceiptEntity receipt = findReceiptOwned(command.userId(), command.receiptId());
        List<ReceiptDraftMapper.StoredFileMeta> files = receiptDraftMapper.readFileMeta(receipt.getUploadedFilesJson());
        List<ReceiptDraftMapper.StoredFileMeta> uploadedFiles = files.stream()
                .filter(it -> "UPLOADED".equalsIgnoreCase(it.status()) && objectStorage.exists(it.objectKey()))
                .toList();
        if (uploadedFiles.isEmpty()) {
            throw new IllegalArgumentException("No uploaded files found for receipt");
        }
        boolean forceReprocess = Boolean.TRUE.equals(command.forceReprocess());
        if (RECEIPT_PROCESSING.equals(receipt.getStatus()) && !forceReprocess) {
            throw new ConflictException("Receipt is already processing");
        }

        OffsetDateTime now = OffsetDateTime.now();
        ReceiptParseJobEntity job = new ReceiptParseJobEntity();
        job.setReceipt(receipt);
        job.setStatus(JOB_QUEUED);
        job.setStage(ReceiptProcessingProgress.STAGE_QUEUED);
        job.setLlmModel(properties.getModelName());
        job.setPromptVersion(properties.getPromptVersion());
        job.setCreatedAt(now);
        job = receiptParseJobRepository.save(job);

        receipt.setStatus(RECEIPT_PROCESSING);
        receipt.setUpdatedAt(now);
        receiptRepository.save(receipt);
        dispatchAsyncAfterCommit(job.getId());
        return new ReceiptProcessQueuedResult(receipt.getId(), job.getId(), JOB_QUEUED);
    }

    @Async("receiptOcrExecutor")
    @Transactional(noRollbackFor = UnprocessableException.class)
    public void executeQueuedJobAsync(UUID jobId) {
        ReceiptParseJobEntity job = receiptParseJobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return;
        }
        if (!JOB_QUEUED.equals(job.getStatus()) && !JOB_RUNNING.equals(job.getStatus())) {
            return;
        }

        ReceiptEntity receipt = job.getReceipt();
        List<ReceiptDraftMapper.StoredFileMeta> files = receiptDraftMapper.readFileMeta(receipt.getUploadedFilesJson());
        List<ReceiptDraftMapper.StoredFileMeta> uploadedFiles = files.stream()
                .filter(it -> "UPLOADED".equalsIgnoreCase(it.status()) && objectStorage.exists(it.objectKey()))
                .toList();
        if (uploadedFiles.isEmpty()) {
            markFailed(
                    receipt,
                    job,
                    ReceiptProcessingProgress.STAGE_OCR_REQUESTING,
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED,
                    "No uploaded files found for receipt");
            return;
        }

        try {
            setJobProgress(job, JOB_RUNNING, ReceiptProcessingProgress.STAGE_OCR_REQUESTING);
            List<StoredReceiptFile> processFiles = uploadedFiles.stream()
                    .map(f -> new StoredReceiptFile(f.fileName(), f.contentType(), f.objectKey()))
                    .toList();
            OcrProcessingResult ocrResult = ocrProcessor.process(processFiles);
            setJobProgress(job, JOB_OCR_DONE, ReceiptProcessingProgress.STAGE_OCR_DONE);

            setJobProgress(job, JOB_OCR_DONE, ReceiptProcessingProgress.STAGE_LLM_REQUESTING);
            ParsedReceiptResult parsedResult = receiptTextParser.parse(ocrResult.rawText(), ocrResult.confidenceScore());
            OcrProcessingResult result = mergeResults(ocrResult, parsedResult);
            setJobProgress(job, JOB_LLM_DONE, ReceiptProcessingProgress.STAGE_LLM_DONE);

            setJobProgress(job, JOB_LLM_DONE, ReceiptProcessingProgress.STAGE_DRAFT_SAVING);
            upsertDraft(receipt, result);

            receipt.setStatus(RECEIPT_READY);
            receipt.setOcrText(result.rawText());
            receipt.setOcrEngine(properties.getImageAdapter().toLowerCase(Locale.ROOT));
            receipt.setOcrVersion(properties.getPromptVersion());
            receipt.setUpdatedAt(OffsetDateTime.now());
            receiptRepository.save(receipt);

            job.setStatus(JOB_SUCCEEDED);
            job.setStage(ReceiptProcessingProgress.STAGE_SUCCEEDED);
            job.setFinishedAt(OffsetDateTime.now());
            job.setConfidenceScore(result.confidenceScore());
            job.setRawLlmOutput(result.rawLlmOutput());
            job.setParsedJson(result.parsedJson());
            job.setErrorCode(null);
            job.setErrorMessage(null);
            receiptParseJobRepository.save(job);
        } catch (ReceiptProcessingException ex) {
            markFailed(receipt, job, ex.getStage(), ex.getErrorCode(), ex.getMessage());
        } catch (UnprocessableException ex) {
            markFailed(
                    receipt,
                    job,
                    job.getStage() == null ? ReceiptProcessingProgress.STAGE_FAILED : job.getStage(),
                    ReceiptProcessingProgress.ERROR_PROCESSING_FAILED,
                    ex.getMessage());
        } catch (Exception ex) {
            String errorCode = ReceiptProcessingProgress.STAGE_DRAFT_SAVING.equals(job.getStage())
                    ? ReceiptProcessingProgress.ERROR_DRAFT_SAVE_FAILED
                    : ReceiptProcessingProgress.ERROR_PROCESSING_FAILED;
            markFailed(
                    receipt,
                    job,
                    job.getStage() == null ? ReceiptProcessingProgress.STAGE_FAILED : job.getStage(),
                    errorCode,
                    "Processing failed");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ReceiptStatusResult getReceipt(GetReceiptQuery query) {
        ReceiptEntity receipt = findReceiptOwned(query.userId(), query.receiptId());
        Optional<ReceiptParseJobEntity> latestJob = receiptParseJobRepository.findTopByReceipt_IdOrderByCreatedAtDesc(query.receiptId());
        return receiptDraftMapper.toReceiptStatus(receipt, latestJob);
    }

    @Override
    @Transactional(readOnly = true)
    public ReceiptDraftResult getDraft(GetDraftQuery query) {
        ReceiptEntity receipt = findReceiptOwned(query.userId(), query.receiptId());
        TransactionDraftEntity draft = transactionDraftRepository.findByReceipt_IdAndUser_Id(query.receiptId(), query.userId())
                .orElseThrow(() -> new NotFoundException("Draft not found"));
        return receiptDraftMapper.toDraftResponse(receipt, draft);
    }

    @Override
    @Transactional
    public ReceiptDraftResult updateDraft(UpdateDraftCommand command) {
        TransactionDraftEntity draft = transactionDraftRepository.findByIdAndUser_Id(command.draftId(), command.userId())
                .orElseThrow(() -> new NotFoundException("Draft not found"));
        if (draft.isConfirmed()) {
            throw new ConflictException("Draft already confirmed");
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
            draft.setCategorySuggested(category);
        }
        if (command.items() != null) {
            List<DraftItemResult> items = command.items().stream()
                    .map(it -> new DraftItemResult(it.name(), it.qty(), it.unitPrice(), it.amount()))
                    .toList();
            draft.setItemsJson(receiptDraftMapper.writeJson(items));
        }

        draft.setUpdatedAt(OffsetDateTime.now());
        TransactionDraftEntity saved = transactionDraftRepository.save(draft);
        return receiptDraftMapper.toDraftResponse(saved.getReceipt(), saved);
    }

    @Override
    @Transactional
    public ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command) {
        String key = normalizeIdempotencyKey(command.idempotencyKey());
        TransactionDraftEntity draft = transactionDraftRepository.findForUpdate(command.draftId(), command.userId())
                .orElseThrow(() -> new NotFoundException("Draft not found"));

        Optional<DraftConfirmRequestEntity> existingReqOpt =
                draftConfirmRequestRepository.findByUser_IdAndDraft_IdAndIdempotencyKey(command.userId(), command.draftId(), key);
        if (existingReqOpt.isPresent() && CONFIRM_SUCCEEDED.equals(existingReqOpt.get().getStatus())) {
            ReceiptDraftMapper.ReceiptConfirmResultPayload response =
                    receiptDraftMapper.readConfirmResponse(existingReqOpt.get().getResponsePayload());
            return new ReceiptConfirmResult(response.draftId(), response.transactionId(), response.status(), response.confirmedAt());
        }
        DraftConfirmRequestEntity confirmRequest = existingReqOpt.orElseGet(() -> {
            DraftConfirmRequestEntity created = new DraftConfirmRequestEntity();
            created.setDraft(draft);
            created.setUser(draft.getUser());
            created.setIdempotencyKey(key);
            created.setStatus(CONFIRM_PROCESSING);
            created.setCreatedAt(OffsetDateTime.now());
            created.setUpdatedAt(OffsetDateTime.now());
            return draftConfirmRequestRepository.save(created);
        });

        if (draft.isConfirmed()) {
            throw new ConflictException("Draft already confirmed");
        }
        AccountEntity account = accountRepository.findById(command.accountId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
        if (!account.getUser().getId().equals(command.userId())) {
            throw new NotFoundException("Account not found");
        }
        CategoryEntity category = resolveCategory(command.userId(), command.categoryId(), draft.getCategorySuggested());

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
                : draft.getPurchasedAt() != null ? draft.getPurchasedAt() : LocalDate.now();
        String note = renderNote(command.noteTemplate(), draft);

        OffsetDateTime now = OffsetDateTime.now();
        TransactionEntity transaction = new TransactionEntity();
        transaction.setUser(draft.getUser());
        transaction.setAccount(account);
        transaction.setCategory(category);
        transaction.setType(transactionType.name());
        transaction.setAmount(finalAmount);
        transaction.setCurrency(account.getCurrency().toUpperCase(Locale.ROOT));
        transaction.setTxnDate(txnDate);
        transaction.setNote(note);
        transaction.setReceiptId(draft.getReceipt() != null ? draft.getReceipt().getId() : null);
        transaction.setSourceDraftId(draft.getId());
        transaction.setCreatedAt(now);
        transaction.setUpdatedAt(now);

        try {
            TransactionEntity saved = transactionRepository.save(transaction);
            draft.setConfirmed(true);
            draft.setConfirmedAt(now);
            draft.setConfirmedTransactionId(saved.getId());
            draft.setUpdatedAt(now);
            transactionDraftRepository.save(draft);
            walletAccountApplicationService.recalculateBalance(new RecalculateBalanceCommand(account.getId()));
            monthlyReportSnapshotService.rebuildMonth(command.userId(), txnDate);

            ReceiptConfirmResult response = new ReceiptConfirmResult(draft.getId(), saved.getId(), "CONFIRMED", now);
            confirmRequest.setStatus(CONFIRM_SUCCEEDED);
            confirmRequest.setResponsePayload(receiptDraftMapper.writeJson(response));
            confirmRequest.setUpdatedAt(now);
            draftConfirmRequestRepository.save(confirmRequest);
            return response;
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Draft already confirmed");
        }
    }

    @Override
    @Transactional
    public AcceptedResult feedback(FeedbackCommand command) {
        ReceiptEntity receipt = findReceiptOwned(command.userId(), command.receiptId());
        ReceiptFeedbackEntity feedback = new ReceiptFeedbackEntity();
        feedback.setReceipt(receipt);
        feedback.setUser(receipt.getUser());
        feedback.setWrongField(command.wrongField().trim());
        feedback.setCorrectedValue(trimToNull(command.correctedValue(), 500));
        feedback.setNote(trimToNull(command.note(), 1000));
        feedback.setCreatedAt(OffsetDateTime.now());
        receiptFeedbackRepository.save(feedback);
        return new AcceptedResult("accepted");
    }

    @Override
    @Transactional
    public int cleanupRawPayloads(OffsetDateTime cutoff) {
        return receiptMaintenanceSupport.cleanupRawPayloads(cutoff);
    }

    @Override
    @Transactional
    public int failTimedOutJobs(OffsetDateTime cutoff) {
        return receiptMaintenanceSupport.failTimedOutJobs(cutoff);
    }

    private void upsertDraft(ReceiptEntity receipt, OcrProcessingResult result) {
        TransactionDraftEntity draft = transactionDraftRepository
                .findByReceipt_IdAndUser_Id(receipt.getId(), receipt.getUser().getId())
                .orElseGet(TransactionDraftEntity::new);
        if (draft.getId() == null) {
            draft.setCreatedAt(OffsetDateTime.now());
        }
        receiptDraftMapper.applyProcessingResult(draft, receipt, result);
        draft.setUpdatedAt(OffsetDateTime.now());
        transactionDraftRepository.save(draft);
    }

    private OcrProcessingResult mergeResults(OcrProcessingResult ocrResult, ParsedReceiptResult parsedResult) {
        List<com.example.kakeibo.contexts.receipt.infrastructure.ocr.OcrProcessor.WarningResult> warnings = new ArrayList<>();
        warnings.addAll(ocrResult.warnings());
        warnings.addAll(parsedResult.warnings());

        BigDecimal confidence = parsedResult.confidenceScore();
        if (confidence == null) {
            confidence = ocrResult.confidenceScore();
        } else if (ocrResult.confidenceScore() != null) {
            confidence = confidence.add(ocrResult.confidenceScore()).divide(new BigDecimal("2"), 4, java.math.RoundingMode.HALF_UP);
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

    private ReceiptEntity findReceiptOwned(UUID userId, UUID receiptId) {
        return receiptRepository.findByIdAndUser_Id(receiptId, userId)
                .orElseThrow(() -> new NotFoundException("Receipt not found"));
    }

    private void validateCreateFile(String contentType, long sizeBytes) {
        validateContentType(contentType);
        if (sizeBytes <= 0 || sizeBytes > properties.getMaxFileSizeBytes()) {
            throw new IllegalArgumentException("Invalid file size");
        }
    }

    private void validateContentType(String contentType) {
        String normalized = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).trim();
        boolean allowed = properties.getAllowedContentTypes().stream()
                .map(v -> v.toLowerCase(Locale.ROOT).trim())
                .anyMatch(normalized::equals);
        if (!allowed) {
            throw new IllegalArgumentException("Unsupported content type: " + contentType);
        }
    }

    private void markFailed(ReceiptEntity receipt, ReceiptParseJobEntity job, String failedStage, String errorCode, String message) {
        log.warn(
                "Receipt OCR job failed receiptId={} jobId={} stage={} errorCode={} message={}",
                receipt.getId(),
                job.getId(),
                failedStage,
                errorCode,
                message);
        OffsetDateTime now = OffsetDateTime.now();
        receipt.setStatus(RECEIPT_FAILED);
        receipt.setUpdatedAt(now);
        receiptRepository.save(receipt);

        job.setStatus(JOB_FAILED);
        job.setStage(failedStage == null ? ReceiptProcessingProgress.STAGE_FAILED : failedStage);
        job.setErrorCode(errorCode);
        job.setErrorMessage(trimToNull(message, 500));
        job.setFinishedAt(now);
        receiptParseJobRepository.save(job);
    }

    private void setJobProgress(ReceiptParseJobEntity job, String status, String stage) {
        job.setStatus(status);
        job.setStage(stage);
        if (job.getStartedAt() == null) {
            job.setStartedAt(OffsetDateTime.now());
        }
        receiptParseJobRepository.save(job);
    }

    private CategoryEntity resolveCategory(UUID userId, UUID requestCategoryId, CategoryEntity fallback) {
        if (requestCategoryId == null) {
            return fallback;
        }
        CategoryEntity category = categoryRepository.findById(requestCategoryId)
                .orElseThrow(() -> new NotFoundException("Category not found"));
        if (!category.getUser().getId().equals(userId)) {
            throw new NotFoundException("Category not found");
        }
        return category;
    }

    private String renderNote(String noteTemplate, TransactionDraftEntity draft) {
        String template = noteTemplate == null || noteTemplate.isBlank()
                ? "{merchant} / OCR receipt"
                : noteTemplate;
        String merchant = draft.getMerchantName() != null ? draft.getMerchantName() : "Unknown merchant";
        String total = draft.getTotal() != null ? draft.getTotal().toPlainString() : "";
        String date = draft.getPurchasedAt() != null ? draft.getPurchasedAt().toString() : "";
        String value = template
                .replace("{merchant}", merchant)
                .replace("{total}", total)
                .replace("{date}", date)
                .trim();
        return trimToNull(value, 500);
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required");
        }
        String normalized = key.trim();
        if (normalized.length() > 120) {
            throw new IllegalArgumentException("Idempotency-Key is too long");
        }
        return normalized;
    }

    private BigDecimal nonNegative(String field, BigDecimal value) {
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(field + " must be >= 0");
        }
        return value;
    }

    private String trimToNull(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }

    private void dispatchAsyncAfterCommit(UUID jobId) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    selfProvider.getObject().executeQueuedJobAsync(jobId);
                }
            });
            return;
        }
        selfProvider.getObject().executeQueuedJobAsync(jobId);
    }
}
