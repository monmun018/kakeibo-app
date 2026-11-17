package kakeibo.contexts.dataportability.csv.application;

import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.domain.CsvDocument;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.csv.domain.CsvImportStatus;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow.AccountCreationHint;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow.Outcome;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
import kakeibo.contexts.dataportability.csv.domain.CsvRawRow;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvDocumentReader;
import kakeibo.contexts.dataportability.csv.infrastructure.ErrorReportCsvWriter;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.KakeiboExportCsvAdapter;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.KakeiboExportCsvAdapter.KakeiboExportCategoryRef;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.KakeiboExportCsvAdapter.KakeiboExportInspection;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.PayPayCsvAdapter;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.PayPayCsvAdapter.PayPayMethodObservation;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountCommandService.CreateAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionDuplicateChecker;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordTransferCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Application service orchestrating preset-based CSV file upload, inspection, configuration, and
 * transactional Ledger commit.
 */
@Service
public class CsvImportCommandService {

    private static final int DEFAULT_TTL_HOURS = 24;
    private static final int MAX_PREVIEW_ROWS = 10;
    private static final String PAYPAY_COMMIT_LOCK_NAMESPACE = "paypay-csv-commit";
    private static final String DEFAULT_EWALLET_ICON = "wallet";
    private static final String DEFAULT_EWALLET_COLOR = "#ef4444";
    private static final String DEFAULT_CARD_ICON = "credit-card";
    private static final String DEFAULT_CARD_COLOR = "#0ea5e9";

    private final CsvImportSessionRepository importSessions;
    private final ExportFileStorage fileStorage;
    private final CsvDocumentReader documentReader;
    private final CsvPresetRegistry presetRegistry;
    private final PayPayCsvAdapter payPayAdapter;
    private final KakeiboExportCsvAdapter kakeiboExportAdapter;
    private final ErrorReportCsvWriter errorReportWriter;
    private final AccountQueryService accountQueries;
    private final AccountCommandService accountCommands;
    private final CategoryQueryService categoryQueries;
    private final ImportedTransactionDuplicateChecker duplicateChecker;
    private final TransactionCommands transactionCommands;
    private final ObjectMapper objectMapper;

    /** Constructs the preset-based CSV import command boundary. */
    public CsvImportCommandService(
            CsvImportSessionRepository importSessions,
            ExportFileStorage fileStorage,
            CsvDocumentReader documentReader,
            CsvPresetRegistry presetRegistry,
            PayPayCsvAdapter payPayAdapter,
            KakeiboExportCsvAdapter kakeiboExportAdapter,
            ErrorReportCsvWriter errorReportWriter,
            AccountQueryService accountQueries,
            AccountCommandService accountCommands,
            CategoryQueryService categoryQueries,
            ImportedTransactionDuplicateChecker duplicateChecker,
            TransactionCommands transactionCommands,
            ObjectMapper objectMapper) {
        this.importSessions = importSessions;
        this.fileStorage = fileStorage;
        this.documentReader = documentReader;
        this.presetRegistry = presetRegistry;
        this.payPayAdapter = payPayAdapter;
        this.kakeiboExportAdapter = kakeiboExportAdapter;
        this.errorReportWriter = errorReportWriter;
        this.accountQueries = accountQueries;
        this.accountCommands = accountCommands;
        this.categoryQueries = categoryQueries;
        this.duplicateChecker = duplicateChecker;
        this.transactionCommands = transactionCommands;
        this.objectMapper = objectMapper;
    }

    /** Lists all registered CSV presets eligible for upload. */
    public List<CsvPresetDescriptor> listPresets() {
        return presetRegistry.listDescriptors();
    }

    /**
     * Reads and matches an uploaded CSV file against registered presets, persists the raw payload,
     * and creates an initial preview session.
     */
    @Transactional
    public UploadPreviewResult uploadAndPreview(
            UUID userId, String filename, byte[] fileBytes, String requestedPresetId) {
        if (fileBytes == null || fileBytes.length == 0) {
            throw CsvPresetException.malformedFile("Uploaded CSV file is empty.");
        }

        // Step 1: Parse CSV structure and match a registered preset before opening a session
        CsvDocument document = documentReader.read(fileBytes);
        CsvPresetAdapter adapter =
                presetRegistry.resolveForUpload(document.headers(), requestedPresetId);
        CsvPresetDescriptor descriptor = adapter.descriptor();

        // Step 2: Persist raw CSV bytes and create the import session aggregate
        UUID sessionId = UuidGenerator.nextUuid();
        String sha256 = computeSha256(fileBytes);
        Path rawPath = fileStorage.resolvePath(sessionId, "payload.csv");
        try (OutputStream os = fileStorage.openOutputStream(rawPath)) {
            os.write(fileBytes);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to persist uploaded CSV payload", ex);
        }

        List<List<String>> previewRows =
                document.rows().stream().limit(MAX_PREVIEW_ROWS).map(CsvRawRow::cells).toList();
        Map<String, Object> defaultOptions = adapter.validateOptions(Map.of());
        Map<String, Object> presetMetadata = buildPresetMetadata(userId, descriptor.presetId(), document);

        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusHours(DEFAULT_TTL_HOURS);
        CsvImportSession session =
                new CsvImportSession(
                        sessionId,
                        userId,
                        filename != null ? filename : "imported.csv",
                        sha256,
                        StandardCharsets.UTF_8.name(),
                        ',',
                        descriptor.presetId(),
                        descriptor.schemaVersion(),
                        serializeJson(defaultOptions),
                        serializeJson(previewRows),
                        rawPath.toString(),
                        document.rows().size(),
                        null,
                        null,
                        UnmatchedFieldStrategy.STRICT,
                        CsvImportStatus.PREVIEWING,
                        0,
                        0,
                        0,
                        0,
                        null,
                        null,
                        null,
                        now,
                        expiresAt);

        importSessions.save(session);

        return new UploadPreviewResult(
                sessionId,
                descriptor.presetId(),
                descriptor.schemaVersion(),
                descriptor.label(),
                StandardCharsets.UTF_8.name(),
                ",",
                document.headers(),
                previewRows,
                document.rows().size(),
                defaultOptions,
                presetMetadata);
    }

    /**
     * Validates and saves preset configuration on a pending session before commit.
     *
     * <p>Rejects legacy pending sessions with {@link CsvSessionReuploadRequiredException} (HTTP 409)
     * and returns {@link CsvConfigurationException} (HTTP 400) with unresolved/invalid reference
     * details so the user can correct selections in Step 2.
     */
    @Transactional
    public CsvImportSession configureSession(
            UUID userId,
            UUID sessionId,
            Map<String, Object> rawOptions,
            UnmatchedFieldStrategy strategy,
            UUID targetAccountId) {
        // Step 1: Lock and validate session lifecycle state
        CsvImportSession session =
                importSessions
                        .findByIdAndUserIdForUpdate(sessionId, userId)
                        .orElseThrow(() -> new NotFoundException("Import session not found"));
        requireMutablePresetSession(session);

        CsvPresetAdapter adapter =
                presetRegistry.requireForSession(session.presetId(), session.presetSchemaVersion());
        UnmatchedFieldStrategy resolvedStrategy =
                strategy != null ? strategy : UnmatchedFieldStrategy.STRICT;

        // Step 2: Validate structural options and inspect file against live user accounts/categories
        Map<String, Object> normalizedOptions = adapter.validateOptions(rawOptions);
        byte[] fileBytes = loadRawPayload(sessionId, session.rawPayloadPath());
        CsvDocument document = documentReader.read(fileBytes);

        UUID persistedTargetAccountId = null;
        if (PayPayCsvAdapter.PRESET_ID.equals(session.presetId())) {
            persistedTargetAccountId =
                    validatePayPayConfiguration(
                            userId,
                            document,
                            normalizedOptions,
                            resolvedStrategy,
                            targetAccountId);
        } else if (KakeiboExportCsvAdapter.PRESET_ID.equals(session.presetId())) {
            validateKakeiboExportConfiguration(userId, document, normalizedOptions);
        }

        // Step 3: Persist validated configuration and transition session to MAPPED
        CsvImportSession updated =
                session.withConfiguration(
                        serializeJson(normalizedOptions),
                        resolvedStrategy,
                        persistedTargetAccountId,
                        null);
        return importSessions.save(updated);
    }

    /**
     * Executes the preset CSV import inside a single serialized {@code READ COMMITTED} transaction.
     *
     * <p>Row-level parse and identity errors are isolated into the optional error report, and failure
     * to persist the error report still allows the commit to succeed with {@code
     * errorReportAvailable = false}. Any session-state error ({@link
     * CsvSessionReuploadRequiredException}), invalid reference/option configuration ({@link
     * CsvConfigurationException}), or unexpected Ledger write failure propagates and rolls back the
     * entire transaction, including any auto-created accounts and session status changes.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CommitResult commitImport(UUID userId, UUID sessionId) {
        // Step 1: Serialize per-user commits before locking the session row or querying duplicate keys
        importSessions.acquireUserCommitLock(userId, PAYPAY_COMMIT_LOCK_NAMESPACE);

        CsvImportSession session =
                importSessions
                        .findByIdAndUserIdForUpdate(sessionId, userId)
                        .orElseThrow(() -> new NotFoundException("Import session not found"));
        requireMutablePresetSession(session);

        CsvPresetAdapter adapter =
                presetRegistry.requireForSession(session.presetId(), session.presetSchemaVersion());
        Map<String, Object> normalizedOptions =
                adapter.validateOptions(deserializeMap(session.presetOptionsJson()));

        // Step 2: Load and parse raw CSV records using the session's bound preset adapter
        byte[] fileBytes = loadRawPayload(sessionId, session.rawPayloadPath());
        CsvDocument document = documentReader.read(fileBytes);
        List<CsvParsedRow> parsedRows = new ArrayList<>(document.rows().size());
        for (CsvRawRow row : document.rows()) {
            parsedRows.add(adapter.parse(row, document.headers(), normalizedOptions));
        }

        // Step 3: Delegate preset-specific deduplication, account resolution, and Ledger recording
        CommitOutcome outcome;
        if (PayPayCsvAdapter.PRESET_ID.equals(session.presetId())) {
            outcome = commitPayPay(userId, session, parsedRows, normalizedOptions);
        } else if (KakeiboExportCsvAdapter.PRESET_ID.equals(session.presetId())) {
            outcome = commitKakeiboExport(userId, session, parsedRows, normalizedOptions);
        } else {
            throw new CsvSessionReuploadRequiredException(
                    "Unsupported session preset: " + session.presetId());
        }

        // Step 4: Sort error rows by file order, write optional error report, and finalize session
        List<CsvParsedRow> sortedInvalid =
                outcome.invalidRows().stream()
                        .sorted(Comparator.comparingInt(CsvParsedRow::rowNumber))
                        .toList();
        String errorReportPath = writeErrorReportIfNeeded(sessionId, sortedInvalid);

        int skippedTotal = sortedInvalid.size() + outcome.filteredCount() + outcome.duplicateCount();
        CsvImportSession completed =
                session.markCommitted(
                        outcome.importedCount(),
                        skippedTotal,
                        outcome.filteredCount(),
                        outcome.duplicateCount(),
                        outcome.importedCount(),
                        sortedInvalid.size(),
                        errorReportPath);
        importSessions.save(completed);

        return new CommitResult(
                sessionId,
                outcome.importedCount(),
                sortedInvalid.size(),
                outcome.filteredCount(),
                outcome.duplicateCount(),
                errorReportPath != null);
    }

    /**
     * Builds best-effort preset configuration inspection metadata for an existing session.
     *
     * <p>Returns an empty map when the session is legacy, already {@code COMMITTED} or {@code
     * EXPIRED}, lacks a stored payload path, or when payload loading/inspection fails.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> inspectSessionMetadata(CsvImportSession session) {
        if (session.isLegacySession()
                || session.status() == CsvImportStatus.COMMITTED
                || session.status() == CsvImportStatus.EXPIRED
                || session.rawPayloadPath() == null) {
            return Map.of();
        }
        try {
            byte[] fileBytes = loadRawPayload(session.id(), session.rawPayloadPath());
            CsvDocument document = documentReader.read(fileBytes);
            return buildPresetMetadata(session.userId(), session.presetId(), document);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private void requireMutablePresetSession(CsvImportSession session) {
        if (session.isLegacySession()) {
            throw new CsvSessionReuploadRequiredException(
                    "Phiên CSV cũ không còn tương thích. Vui lòng tải lại file CSV để nhận diện preset.");
        }
        if (session.status() == CsvImportStatus.COMMITTED) {
            throw new ConflictException("Import session is already committed");
        }
        if (session.status() == CsvImportStatus.EXPIRED) {
            throw new CsvSessionReuploadRequiredException(
                    "Phiên nhập CSV đã hết hạn. Vui lòng tải lại file CSV.");
        }
    }

    private UUID validatePayPayConfiguration(
            UUID userId,
            CsvDocument document,
            Map<String, Object> options,
            UnmatchedFieldStrategy strategy,
            UUID targetAccountId) {
        String accountMode = String.valueOf(options.get("accountMode"));
        Map<UUID, AccountResult> activeAccountsById = loadActiveAccountsById(userId);

        if (PayPayCsvAdapter.ACCOUNT_MODE_SINGLE.equals(accountMode)) {
            if (targetAccountId == null) {
                throw new CsvConfigurationException(
                        "CSV_INVALID_CONFIGURATION",
                        "Vui lòng chọn một tài khoản JPY cho chế độ một tài khoản.",
                        Map.of("missingTargetAccount", true));
            }
            AccountResult account = requireActiveJpyAccount(activeAccountsById, targetAccountId, "targetAccount");
            return account.id();
        }

        // BY_METHOD mode: inspect all non-filtered valid candidate rows in the file
        @SuppressWarnings("unchecked")
        Map<String, String> methodAccountIds =
                (Map<String, String>) options.getOrDefault("methodAccountIds", Map.of());

        Map<String, MethodTargetRequirement> requiredMethods = new LinkedHashMap<>();
        for (CsvRawRow row : document.rows()) {
            CsvParsedRow parsed = payPayAdapter.parse(row, document.headers(), options);
            if (parsed.outcome() == Outcome.CANDIDATE) {
                requiredMethods.putIfAbsent(
                        parsed.sourceAccountRef(),
                        new MethodTargetRequirement(
                                parsed.sourceAccountRef(),
                                parsed.sourceAccountLabel(),
                                parsed.accountCreationHint()));
            }
        }

        validatePayPayMethodMappings(
                requiredMethods.values(), methodAccountIds, strategy, activeAccountsById);
        return null;
    }

    private void validatePayPayMethodMappings(
            Iterable<MethodTargetRequirement> requiredMethods,
            Map<String, String> methodAccountIds,
            UnmatchedFieldStrategy strategy,
            Map<UUID, AccountResult> activeAccountsById) {
        List<String> missingMethods = new ArrayList<>();
        List<String> nonAutoCreatableMethods = new ArrayList<>();
        List<String> invalidAccounts = new ArrayList<>();
        List<String> currencyMismatchAccounts = new ArrayList<>();

        for (MethodTargetRequirement req : requiredMethods) {
            String rawAccountId = methodAccountIds.get(req.methodKey());
            if (rawAccountId != null && !rawAccountId.isBlank()) {
                UUID accountId = parseUuidOrNull(rawAccountId);
                AccountResult account = accountId != null ? activeAccountsById.get(accountId) : null;
                if (account == null) {
                    invalidAccounts.add(req.displayLabel());
                } else if (account.currency() != Currency.JPY) {
                    currencyMismatchAccounts.add(req.displayLabel() + " (" + account.name() + ")");
                }
            } else if (strategy == UnmatchedFieldStrategy.AUTO_CREATE && req.hint().autoCreatable()) {
                // Valid: eligible for automatic creation at commit time
            } else {
                missingMethods.add(req.displayLabel());
                if (strategy == UnmatchedFieldStrategy.AUTO_CREATE && !req.hint().autoCreatable()) {
                    nonAutoCreatableMethods.add(req.displayLabel());
                }
            }
        }

        if (!missingMethods.isEmpty()
                || !invalidAccounts.isEmpty()
                || !currencyMismatchAccounts.isEmpty()) {
            Map<String, Object> details = new LinkedHashMap<>();
            if (!missingMethods.isEmpty()) {
                details.put("missingMethods", missingMethods);
            }
            if (!nonAutoCreatableMethods.isEmpty()) {
                details.put("nonAutoCreatableMethods", nonAutoCreatableMethods);
            }
            if (!invalidAccounts.isEmpty()) {
                details.put("invalidAccounts", invalidAccounts);
            }
            if (!currencyMismatchAccounts.isEmpty()) {
                details.put("currencyMismatchAccounts", currencyMismatchAccounts);
            }
            throw new CsvConfigurationException(
                    "CSV_INVALID_CONFIGURATION",
                    buildPayPayConfigErrorMessage(
                            missingMethods, invalidAccounts, currencyMismatchAccounts),
                    details);
        }
    }

    private String buildPayPayConfigErrorMessage(
            List<String> missingMethods,
            List<String> invalidAccounts,
            List<String> currencyMismatchAccounts) {
        List<String> parts = new ArrayList<>();
        if (!missingMethods.isEmpty()) {
            parts.add("Chưa ghép tài khoản cho phương thức: " + String.join(", ", missingMethods));
        }
        if (!invalidAccounts.isEmpty()) {
            parts.add("Tài khoản không hợp lệ hoặc đã lưu trữ cho: " + String.join(", ", invalidAccounts));
        }
        if (!currencyMismatchAccounts.isEmpty()) {
            parts.add(
                    "Tài khoản không dùng tiền tệ JPY: " + String.join(", ", currencyMismatchAccounts));
        }
        return String.join(". ", parts);
    }

    private CommitOutcome commitPayPay(
            UUID userId,
            CsvImportSession session,
            List<CsvParsedRow> parsedRows,
            Map<String, Object> options) {
        List<CsvParsedRow> invalidRows = new ArrayList<>();
        List<CsvParsedRow> candidateRows = new ArrayList<>();
        int filteredCount = 0;

        for (CsvParsedRow row : parsedRows) {
            switch (row.outcome()) {
                case INVALID -> invalidRows.add(row);
                case FILTERED -> filteredCount++;
                case CANDIDATE -> candidateRows.add(row);
            }
        }

        // Step 1: Detect ambiguous duplicate keys within the file (same key, different normalized methods)
        Map<String, List<CsvParsedRow>> byDedupeKey = new LinkedHashMap<>();
        for (CsvParsedRow row : candidateRows) {
            byDedupeKey.computeIfAbsent(row.dedupeKey(), k -> new ArrayList<>()).add(row);
        }

        Set<String> ambiguousKeys = new HashSet<>();
        for (Map.Entry<String, List<CsvParsedRow>> entry : byDedupeKey.entrySet()) {
            List<CsvParsedRow> group = entry.getValue();
            if (group.size() > 1) {
                Set<String> distinctMethods = new HashSet<>();
                for (CsvParsedRow row : group) {
                    distinctMethods.add(row.sourceAccountRef());
                }
                if (distinctMethods.size() > 1) {
                    ambiguousKeys.add(entry.getKey());
                }
            }
        }

        // Step 2: Filter out ambiguous rows and check DB + in-file duplicates before touching accounts
        List<CsvParsedRow> rowsToWrite = new ArrayList<>();
        Set<String> acceptedKeysInFile = new HashSet<>();
        int duplicateCount = 0;

        for (CsvParsedRow row : candidateRows) {
            if (ambiguousKeys.contains(row.dedupeKey())) {
                invalidRows.add(
                        CsvParsedRow.invalid(
                                row.rowNumber(),
                                row.txnDate(),
                                row.amount(),
                                row.type(),
                                row.sourceAccountLabel(),
                                null,
                                null,
                                row.counterparty(),
                                PayPayCsvAdapter.REASON_AMBIGUOUS_ROW_IDENTITY,
                                row.rawLine()));
                continue;
            }
            if (acceptedKeysInFile.contains(row.dedupeKey())) {
                duplicateCount++;
                continue;
            }
            if (duplicateChecker.hasIdempotencyKey(userId, row.dedupeKey())) {
                duplicateCount++;
                continue;
            }
            acceptedKeysInFile.add(row.dedupeKey());
            rowsToWrite.add(row);
        }

        // Step 3: Validate and resolve accounts only for rows that will actually be recorded
        String accountMode = String.valueOf(options.get("accountMode"));
        Map<UUID, AccountResult> activeAccountsById = loadActiveAccountsById(userId);
        Map<String, UUID> resolvedAccountsByMethod = new HashMap<>();

        if (PayPayCsvAdapter.ACCOUNT_MODE_SINGLE.equals(accountMode)) {
            if (session.targetAccountId() == null) {
                throw new CsvConfigurationException(
                        "CSV_INVALID_CONFIGURATION",
                        "Vui lòng chọn một tài khoản JPY cho chế độ một tài khoản.",
                        Map.of("missingTargetAccount", true));
            }
            AccountResult singleAccount =
                    requireActiveJpyAccount(activeAccountsById, session.targetAccountId(), "targetAccount");
            for (CsvParsedRow row : rowsToWrite) {
                resolvedAccountsByMethod.put(row.sourceAccountRef(), singleAccount.id());
            }
        } else {
            @SuppressWarnings("unchecked")
            Map<String, String> methodAccountIds =
                    (Map<String, String>) options.getOrDefault("methodAccountIds", Map.of());

            Map<String, MethodTargetRequirement> requiredForWrite = new LinkedHashMap<>();
            for (CsvParsedRow row : rowsToWrite) {
                requiredForWrite.putIfAbsent(
                        row.sourceAccountRef(),
                        new MethodTargetRequirement(
                                row.sourceAccountRef(),
                                row.sourceAccountLabel(),
                                row.accountCreationHint()));
            }

            validatePayPayMethodMappings(
                    requiredForWrite.values(),
                    methodAccountIds,
                    session.unmatchedStrategy(),
                    activeAccountsById);

            for (MethodTargetRequirement req : requiredForWrite.values()) {
                String rawAccountId = methodAccountIds.get(req.methodKey());
                if (rawAccountId != null && !rawAccountId.isBlank()) {
                    resolvedAccountsByMethod.put(req.methodKey(), UUID.fromString(rawAccountId));
                } else {
                    AccountResult created = createPayPayMethodAccount(userId, req.hint());
                    resolvedAccountsByMethod.put(req.methodKey(), created.id());
                }
            }
        }

        // Step 4: Write accepted rows to Ledger via RecordImportedTransactionCommand
        OffsetDateTime now = OffsetDateTime.now();
        for (CsvParsedRow row : rowsToWrite) {
            UUID accountId = resolvedAccountsByMethod.get(row.sourceAccountRef());
            TransactionSource source =
                    new TransactionSource(
                            "csv_import",
                            "paypay",
                            row.sourceAccountRef(),
                            row.providerTransactionId(),
                            null,
                            null,
                            session.fileSha256(),
                            null,
                            row.dedupeKey(),
                            null,
                            now,
                            now);
            transactionCommands.recordImportedTransaction(
                    new RecordImportedTransactionCommand(
                            userId,
                            accountId,
                            null,
                            row.type(),
                            new Money(row.amount(), Currency.JPY),
                            row.txnDate(),
                            row.counterparty(),
                            null,
                            PostingStatus.POSTED,
                            false,
                            row.dedupeKey(),
                            now,
                            source));
        }

        return new CommitOutcome(rowsToWrite.size(), filteredCount, duplicateCount, invalidRows);
    }

    private AccountResult createPayPayMethodAccount(UUID userId, AccountCreationHint hint) {
        boolean isCard = hint.accountType() == AccountType.CARD;
        return accountCommands.createAccount(
                new CreateAccountCommand(
                        userId,
                        hint.suggestedName(),
                        hint.accountType(),
                        Currency.JPY,
                        isCard ? DEFAULT_CARD_ICON : DEFAULT_EWALLET_ICON,
                        isCard ? DEFAULT_CARD_COLOR : DEFAULT_EWALLET_COLOR,
                        BigDecimal.ZERO,
                        hint.accountProvider()));
    }

    private KakeiboExportResolvedRefs validateKakeiboExportConfiguration(
            UUID userId, CsvDocument document, Map<String, Object> options) {
        List<CsvParsedRow> candidates = new ArrayList<>();
        for (CsvRawRow row : document.rows()) {
            CsvParsedRow parsed = kakeiboExportAdapter.parse(row, document.headers(), options);
            if (parsed.outcome() == Outcome.CANDIDATE) {
                candidates.add(parsed);
            }
        }
        return resolveKakeiboExportReferences(userId, candidates, options);
    }

    private CommitOutcome commitKakeiboExport(
            UUID userId,
            CsvImportSession session,
            List<CsvParsedRow> parsedRows,
            Map<String, Object> options) {
        List<CsvParsedRow> invalidRows = new ArrayList<>();
        List<CsvParsedRow> candidateRows = new ArrayList<>();
        for (CsvParsedRow row : parsedRows) {
            if (row.outcome() == Outcome.INVALID) {
                invalidRows.add(row);
            } else if (row.outcome() == Outcome.CANDIDATE) {
                candidateRows.add(row);
            }
        }

        KakeiboExportResolvedRefs refs =
                resolveKakeiboExportReferences(userId, candidateRows, options);
        OffsetDateTime now = OffsetDateTime.now();

        for (CsvParsedRow row : candidateRows) {
            UUID accountId = refs.accountsByFileRef().get(row.sourceAccountRef());
            TransactionSource source =
                    new TransactionSource(
                            "csv_import",
                            "kakeibo_export",
                            row.sourceAccountRef(),
                            null,
                            null,
                            null,
                            session.fileSha256(),
                            null,
                            null,
                            null,
                            now,
                            now);
            if (row.type() == TransactionType.TRANSFER) {
                UUID toAccountId = refs.accountsByFileRef().get(row.toAccountRef());
                transactionCommands.recordTransfer(
                        new RecordTransferCommand(
                                userId,
                                "kakeibo-export-" + session.id() + "-" + row.rowNumber(),
                                accountId,
                                toAccountId,
                                row.amount(),
                                row.txnDate(),
                                row.note(),
                                source));
            } else {
                UUID categoryId =
                        row.categoryRef() != null
                                ? refs.categoriesByFileRef()
                                        .get(
                                                KakeiboExportCsvAdapter.buildCategoryMappingKey(
                                                        row.type(), row.categoryRef()))
                                : null;
                transactionCommands.recordImportedTransaction(
                        new RecordImportedTransactionCommand(
                                userId,
                                accountId,
                                categoryId,
                                row.type(),
                                new Money(row.amount(), row.currency()),
                                row.txnDate(),
                                row.counterparty(),
                                row.note(),
                                PostingStatus.POSTED,
                                false,
                                "kakeibo-export:" + session.id() + ":" + row.rowNumber(),
                                now,
                                source));
            }
        }

        return new CommitOutcome(candidateRows.size(), 0, 0, invalidRows);
    }

    private KakeiboExportResolvedRefs resolveKakeiboExportReferences(
            UUID userId, List<CsvParsedRow> candidates, Map<String, Object> options) {
        @SuppressWarnings("unchecked")
        Map<String, String> explicitAccountMap =
                (Map<String, String>) options.getOrDefault("accountMappings", Map.of());
        @SuppressWarnings("unchecked")
        Map<String, String> explicitCategoryMap =
                (Map<String, String>) options.getOrDefault("categoryMappings", Map.of());

        Map<UUID, AccountResult> activeAccountsById = loadActiveAccountsById(userId);
        Map<String, List<AccountResult>> accountsByNormalizedName = groupAccountsByName(activeAccountsById);
        Map<UUID, CategoryResult> categoriesById = loadCategoriesById(userId);
        Map<String, List<CategoryResult>> categoriesByNormalizedName = groupCategoriesByName(categoriesById);

        Set<String> missingAccounts = new LinkedHashSet<>();
        Set<String> ambiguousAccounts = new LinkedHashSet<>();
        Set<String> invalidAccounts = new LinkedHashSet<>();
        Set<String> currencyMismatches = new LinkedHashSet<>();
        Set<String> sameTransferAccounts = new LinkedHashSet<>();

        Set<String> missingCategories = new LinkedHashSet<>();
        Set<String> ambiguousCategories = new LinkedHashSet<>();
        Set<String> invalidCategories = new LinkedHashSet<>();
        Set<String> categoryTypeMismatches = new LinkedHashSet<>();

        Map<String, UUID> resolvedAccounts = new LinkedHashMap<>();
        Map<String, UUID> resolvedCategories = new LinkedHashMap<>();

        for (CsvParsedRow row : candidates) {
            AccountResult sourceAccount =
                    resolveSingleKakeiboAccount(
                            row.sourceAccountRef(),
                            row.currency(),
                            explicitAccountMap,
                            activeAccountsById,
                            accountsByNormalizedName,
                            missingAccounts,
                            ambiguousAccounts,
                            invalidAccounts,
                            currencyMismatches);
            if (sourceAccount != null) {
                resolvedAccounts.put(row.sourceAccountRef(), sourceAccount.id());
            }

            if (row.type() == TransactionType.TRANSFER) {
                AccountResult destAccount =
                        resolveSingleKakeiboAccount(
                                row.toAccountRef(),
                                row.currency(),
                                explicitAccountMap,
                                activeAccountsById,
                                accountsByNormalizedName,
                                missingAccounts,
                                ambiguousAccounts,
                                invalidAccounts,
                                currencyMismatches);
                if (destAccount != null) {
                    resolvedAccounts.put(row.toAccountRef(), destAccount.id());
                }
                if (sourceAccount != null
                        && destAccount != null
                        && sourceAccount.id().equals(destAccount.id())) {
                    sameTransferAccounts.add(
                            row.sourceAccountRef() + " -> " + row.toAccountRef());
                }
            } else if (row.categoryRef() != null) {
                CategoryResult category =
                        resolveSingleKakeiboCategory(
                                row.categoryRef(),
                                row.type(),
                                explicitCategoryMap,
                                categoriesById,
                                categoriesByNormalizedName,
                                missingCategories,
                                ambiguousCategories,
                                invalidCategories,
                                categoryTypeMismatches);
                if (category != null) {
                    resolvedCategories.put(
                            KakeiboExportCsvAdapter.buildCategoryMappingKey(
                                    row.type(), row.categoryRef()),
                            category.id());
                }
            }
        }

        if (!missingAccounts.isEmpty()
                || !ambiguousAccounts.isEmpty()
                || !invalidAccounts.isEmpty()
                || !currencyMismatches.isEmpty()
                || !sameTransferAccounts.isEmpty()
                || !missingCategories.isEmpty()
                || !ambiguousCategories.isEmpty()
                || !invalidCategories.isEmpty()
                || !categoryTypeMismatches.isEmpty()) {
            Map<String, Object> details = new LinkedHashMap<>();
            if (!missingAccounts.isEmpty()) details.put("missingAccounts", List.copyOf(missingAccounts));
            if (!ambiguousAccounts.isEmpty())
                details.put("ambiguousAccounts", List.copyOf(ambiguousAccounts));
            if (!invalidAccounts.isEmpty()) details.put("invalidAccounts", List.copyOf(invalidAccounts));
            if (!currencyMismatches.isEmpty())
                details.put("currencyMismatchAccounts", List.copyOf(currencyMismatches));
            if (!sameTransferAccounts.isEmpty())
                details.put("sameTransferAccounts", List.copyOf(sameTransferAccounts));
            if (!missingCategories.isEmpty())
                details.put("missingCategories", List.copyOf(missingCategories));
            if (!ambiguousCategories.isEmpty())
                details.put("ambiguousCategories", List.copyOf(ambiguousCategories));
            if (!invalidCategories.isEmpty())
                details.put("invalidCategories", List.copyOf(invalidCategories));
            if (!categoryTypeMismatches.isEmpty())
                details.put("categoryTypeMismatches", List.copyOf(categoryTypeMismatches));

            throw new CsvConfigurationException(
                    "CSV_INVALID_CONFIGURATION",
                    buildKakeiboExportConfigErrorMessage(details),
                    details);
        }

        return new KakeiboExportResolvedRefs(resolvedAccounts, resolvedCategories);
    }

    private AccountResult resolveSingleKakeiboAccount(
            String fileAccountName,
            Currency rowCurrency,
            Map<String, String> explicitMap,
            Map<UUID, AccountResult> activeAccountsById,
            Map<String, List<AccountResult>> accountsByName,
            Set<String> missing,
            Set<String> ambiguous,
            Set<String> invalid,
            Set<String> currencyMismatches) {
        String explicitId = explicitMap.get(fileAccountName);
        AccountResult resolved = null;
        if (explicitId != null && !explicitId.isBlank()) {
            UUID id = parseUuidOrNull(explicitId);
            resolved = id != null ? activeAccountsById.get(id) : null;
            if (resolved == null) {
                invalid.add(fileAccountName);
                return null;
            }
        } else {
            List<AccountResult> matches =
                    accountsByName.getOrDefault(fileAccountName.trim().toLowerCase(Locale.ROOT), List.of());
            if (matches.isEmpty()) {
                missing.add(fileAccountName);
                return null;
            }
            if (matches.size() > 1) {
                ambiguous.add(fileAccountName);
                return null;
            }
            resolved = matches.getFirst();
        }

        if (resolved.currency() != rowCurrency) {
            currencyMismatches.add(
                    fileAccountName
                            + " ("
                            + rowCurrency.name()
                            + " vs "
                            + resolved.name()
                            + ":"
                            + resolved.currency().name()
                            + ")");
            return null;
        }
        return resolved;
    }

    private CategoryResult resolveSingleKakeiboCategory(
            String fileCategoryName,
            TransactionType rowType,
            Map<String, String> explicitMap,
            Map<UUID, CategoryResult> categoriesById,
            Map<String, List<CategoryResult>> categoriesByName,
            Set<String> missing,
            Set<String> ambiguous,
            Set<String> invalid,
            Set<String> typeMismatches) {
        CategoryType expectedType =
                rowType == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
        String typedKey =
                KakeiboExportCsvAdapter.buildCategoryMappingKey(rowType, fileCategoryName);
        String displayRef =
                fileCategoryName + " (" + rowType.name().toLowerCase(Locale.ROOT) + ")";

        String explicitId = explicitMap.get(typedKey);
        if (explicitId == null || explicitId.isBlank()) {
            explicitId = explicitMap.get(fileCategoryName);
        }

        CategoryResult resolved;
        if (explicitId != null && !explicitId.isBlank()) {
            UUID id = parseUuidOrNull(explicitId);
            resolved = id != null ? categoriesById.get(id) : null;
            if (resolved == null) {
                invalid.add(displayRef);
                return null;
            }
        } else {
            List<CategoryResult> allNameMatches =
                    categoriesByName.getOrDefault(
                            fileCategoryName.trim().toLowerCase(Locale.ROOT), List.of());
            if (allNameMatches.isEmpty()) {
                missing.add(displayRef);
                return null;
            }
            List<CategoryResult> typeMatches =
                    allNameMatches.stream().filter(c -> c.type() == expectedType).toList();
            if (typeMatches.isEmpty()) {
                typeMismatches.add(displayRef + " -> " + allNameMatches.getFirst().name());
                return null;
            }
            if (typeMatches.size() > 1) {
                ambiguous.add(displayRef);
                return null;
            }
            resolved = typeMatches.getFirst();
        }

        if (resolved.type() != expectedType) {
            typeMismatches.add(displayRef + " -> " + resolved.name());
            return null;
        }
        return resolved;
    }

    @SuppressWarnings("unchecked")
    private String buildKakeiboExportConfigErrorMessage(Map<String, Object> details) {
        List<String> parts = new ArrayList<>();
        if (details.containsKey("missingAccounts")) {
            parts.add(
                    "Thiếu tài khoản: "
                            + String.join(", ", (List<String>) details.get("missingAccounts")));
        }
        if (details.containsKey("ambiguousAccounts")) {
            parts.add(
                    "Trùng tên tài khoản cần chọn rõ: "
                            + String.join(", ", (List<String>) details.get("ambiguousAccounts")));
        }
        if (details.containsKey("currencyMismatchAccounts")) {
            parts.add(
                    "Sai tiền tệ tài khoản: "
                            + String.join(
                                    ", ", (List<String>) details.get("currencyMismatchAccounts")));
        }
        if (details.containsKey("sameTransferAccounts")) {
            parts.add(
                    "Tài khoản chuyển khoản nguồn và đích trùng nhau: "
                            + String.join(", ", (List<String>) details.get("sameTransferAccounts")));
        }
        if (details.containsKey("missingCategories")) {
            parts.add(
                    "Thiếu danh mục: "
                            + String.join(", ", (List<String>) details.get("missingCategories")));
        }
        if (details.containsKey("ambiguousCategories")) {
            parts.add(
                    "Trùng tên danh mục cần chọn rõ: "
                            + String.join(", ", (List<String>) details.get("ambiguousCategories")));
        }
        if (details.containsKey("categoryTypeMismatches")) {
            parts.add(
                    "Sai loại danh mục (thu/chi): "
                            + String.join(", ", (List<String>) details.get("categoryTypeMismatches")));
        }
        if (details.containsKey("invalidAccounts") || details.containsKey("invalidCategories")) {
            parts.add("Có tài khoản hoặc danh mục không hợp lệ");
        }
        return String.join(". ", parts);
    }

    private Map<String, Object> buildPresetMetadata(
            UUID userId, String presetId, CsvDocument document) {
        Map<UUID, AccountResult> activeAccountsById = loadActiveAccountsById(userId);
        Map<String, List<AccountResult>> accountsByName = groupAccountsByName(activeAccountsById);

        if (PayPayCsvAdapter.PRESET_ID.equals(presetId)) {
            List<PayPayMethodObservation> methods =
                    payPayAdapter.inspectMethods(document.rows(), document.headers());
            List<Map<String, Object>> methodDtos = new ArrayList<>();
            for (PayPayMethodObservation m : methods) {
                List<AccountResult> matches =
                        accountsByName.getOrDefault(
                                m.displayLabel().trim().toLowerCase(Locale.ROOT), List.of());
                List<AccountResult> jpyMatches =
                        matches.stream().filter(a -> a.currency() == Currency.JPY).toList();
                UUID suggestedId = jpyMatches.size() == 1 ? jpyMatches.getFirst().id() : null;

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("methodKey", m.methodKey());
                item.put("displayLabel", m.displayLabel());
                item.put("autoCreatable", m.autoCreatable());
                item.put("combinedSource", m.combinedSource());
                item.put("suggestedAccountType", m.suggestedAccountType());
                item.put("suggestedProvider", m.suggestedProvider());
                item.put("defaultRowCount", m.defaultRowCount());
                item.put("withPointsRowCount", m.withPointsRowCount());
                item.put("suggestedAccountId", suggestedId);
                methodDtos.add(item);
            }
            return Map.of("paypay", Map.of("methods", methodDtos));
        }

        if (KakeiboExportCsvAdapter.PRESET_ID.equals(presetId)) {
            KakeiboExportInspection inspection =
                    kakeiboExportAdapter.inspectReferences(document.rows(), document.headers());
            Map<UUID, CategoryResult> categoriesById = loadCategoriesById(userId);
            Map<String, List<CategoryResult>> categoriesByName =
                    groupCategoriesByName(categoriesById);

            List<Map<String, Object>> accountItems = new ArrayList<>();
            for (Map.Entry<String, Set<String>> entry : inspection.accountCurrencies().entrySet()) {
                List<AccountResult> matches =
                        accountsByName.getOrDefault(
                                entry.getKey().trim().toLowerCase(Locale.ROOT), List.of());
                boolean ambiguous = matches.size() > 1;
                UUID suggestedId =
                        matches.size() == 1
                                        && entry.getValue().size() == 1
                                        && entry.getValue()
                                                .contains(matches.getFirst().currency().name())
                                ? matches.getFirst().id()
                                : null;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", entry.getKey());
                item.put("currencies", List.copyOf(entry.getValue()));
                item.put("suggestedAccountId", suggestedId);
                item.put("ambiguous", ambiguous);
                accountItems.add(item);
            }

            List<Map<String, Object>> categoryItems = new ArrayList<>();
            for (KakeiboExportCategoryRef ref : inspection.categoryRefs()) {
                CategoryType expectedType =
                        "income".equalsIgnoreCase(ref.transactionType())
                                ? CategoryType.INCOME
                                : CategoryType.EXPENSE;
                List<CategoryResult> matches =
                        categoriesByName.getOrDefault(
                                ref.name().trim().toLowerCase(Locale.ROOT), List.of());
                List<CategoryResult> typeMatches =
                        matches.stream().filter(c -> c.type() == expectedType).toList();
                boolean ambiguous = typeMatches.size() > 1;
                UUID suggestedId = typeMatches.size() == 1 ? typeMatches.getFirst().id() : null;

                Map<String, Object> item = new LinkedHashMap<>();
                item.put("mappingKey", ref.mappingKey());
                item.put("name", ref.name());
                item.put("transactionType", ref.transactionType());
                item.put("transactionTypes", List.of(ref.transactionType()));
                item.put("suggestedCategoryId", suggestedId);
                item.put("ambiguous", ambiguous);
                categoryItems.add(item);
            }

            return Map.of(
                    "kakeiboExport",
                    Map.of("accounts", accountItems, "categories", categoryItems));
        }

        return Map.of();
    }

    private AccountResult requireActiveJpyAccount(
            Map<UUID, AccountResult> activeAccountsById, UUID accountId, String roleLabel) {
        AccountResult account = activeAccountsById.get(accountId);
        if (account == null) {
            throw new CsvConfigurationException(
                    "CSV_INVALID_CONFIGURATION",
                    "Tài khoản đã chọn không tồn tại hoặc đã lưu trữ.",
                    Map.of("invalidAccounts", List.of(roleLabel)));
        }
        if (account.currency() != Currency.JPY) {
            throw new CsvConfigurationException(
                    "CSV_INVALID_CONFIGURATION",
                    "Tài khoản " + account.name() + " không dùng tiền tệ JPY.",
                    Map.of("currencyMismatchAccounts", List.of(account.name())));
        }
        return account;
    }

    private Map<UUID, AccountResult> loadActiveAccountsById(UUID userId) {
        Map<UUID, AccountResult> result = new LinkedHashMap<>();
        for (AccountResult a : accountQueries.listByUser(new ListAccountsQuery(userId))) {
            if (a.archivedAt() == null) {
                result.put(a.id(), a);
            }
        }
        return result;
    }

    private Map<String, List<AccountResult>> groupAccountsByName(
            Map<UUID, AccountResult> activeAccountsById) {
        Map<String, List<AccountResult>> grouped = new HashMap<>();
        for (AccountResult a : activeAccountsById.values()) {
            grouped.computeIfAbsent(a.name().trim().toLowerCase(Locale.ROOT), k -> new ArrayList<>())
                    .add(a);
        }
        return grouped;
    }

    private Map<UUID, CategoryResult> loadCategoriesById(UUID userId) {
        Map<UUID, CategoryResult> result = new LinkedHashMap<>();
        for (CategoryResult c : categoryQueries.listByUser(new ListCategoriesQuery(userId))) {
            result.put(c.id(), c);
        }
        return result;
    }

    private Map<String, List<CategoryResult>> groupCategoriesByName(
            Map<UUID, CategoryResult> categoriesById) {
        Map<String, List<CategoryResult>> grouped = new HashMap<>();
        for (CategoryResult c : categoriesById.values()) {
            grouped.computeIfAbsent(c.name().trim().toLowerCase(Locale.ROOT), k -> new ArrayList<>())
                    .add(c);
        }
        return grouped;
    }

    private byte[] loadRawPayload(UUID sessionId, String rawPayloadPath) {
        try (InputStream is = fileStorage.openInputStream(rawPayloadPath)) {
            return is.readAllBytes();
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Could not read uploaded payload for session: " + sessionId, ex);
        }
    }

    private String writeErrorReportIfNeeded(UUID sessionId, List<CsvParsedRow> invalidRows) {
        if (invalidRows.isEmpty()) {
            return null;
        }
        Path errorPath = fileStorage.resolvePath(sessionId, "error_report.csv");
        try (OutputStream os = fileStorage.openOutputStream(errorPath)) {
            errorReportWriter.write(invalidRows, os);
            return errorPath.toString();
        } catch (Exception ex) {
            return null;
        }
    }

    private UUID parseUuidOrNull(String raw) {
        try {
            return UUID.fromString(raw.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private String computeSha256(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            return "unknown";
        }
    }

    private String serializeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private Map<String, Object> deserializeMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private record MethodTargetRequirement(
            String methodKey, String displayLabel, AccountCreationHint hint) {}

    private record KakeiboExportResolvedRefs(
            Map<String, UUID> accountsByFileRef, Map<String, UUID> categoriesByFileRef) {}

    private record CommitOutcome(
            int importedCount, int filteredCount, int duplicateCount, List<CsvParsedRow> invalidRows) {}

    /** Carries initial preset upload detection, sample rows, and configuration metadata. */
    public record UploadPreviewResult(
            UUID sessionId,
            String presetId,
            int schemaVersion,
            String presetLabel,
            String detectedEncoding,
            String detectedDelimiter,
            List<String> headers,
            List<List<String>> previewRows,
            int totalRows,
            Map<String, Object> defaultOptions,
            Map<String, Object> presetMetadata) {}

    /** Carries final commit outcome statistics across all four row buckets. */
    public record CommitResult(
            UUID sessionId,
            int importedCount,
            int errorCount,
            int filteredCount,
            int duplicateCount,
            boolean errorReportAvailable) {}
}
