package kakeibo.contexts.dataportability.csv.application;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.csv.domain.CsvImportStatus;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;
import kakeibo.contexts.dataportability.csv.infrastructure.ColumnAutoDetector;
import kakeibo.contexts.dataportability.csv.infrastructure.ColumnAutoDetector.DetectionResult;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionReader;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionReader.ParsedRow;
import kakeibo.contexts.dataportability.csv.infrastructure.ErrorReportCsvWriter;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountCommandService.CreateAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.category.application.CategoryCommandService;
import kakeibo.contexts.ledger.category.application.CategoryCommandService.CreateCategoryCommand;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.ListCategoriesQuery;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.RecordTransferCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Application service orchestrating CSV file upload, preview, mapping, and ledger commit. */
@Service
public class CsvImportCommandService {

    private static final int DEFAULT_TTL_HOURS = 24;
    private static final int DEFAULT_CATEGORY_SORT_ORDER = 0;
    private static final String DEFAULT_CATEGORY_ICON = "dots";
    private static final String DEFAULT_CATEGORY_COLOR = "#9ca3af";

    private final CsvImportSessionRepository importSessions;
    private final ExportFileStorage fileStorage;
    private final ColumnAutoDetector columnAutoDetector;
    private final CsvTransactionReader csvReader;
    private final ErrorReportCsvWriter errorReportWriter;
    private final AccountQueryService accountQueries;
    private final AccountCommandService accountCommands;
    private final CategoryQueryService categoryQueries;
    private final CategoryCommandService categoryCommands;
    private final TransactionCommands transactionCommands;
    private final ObjectMapper objectMapper;

    /** Constructs the CSV import command boundary. */
    public CsvImportCommandService(
            CsvImportSessionRepository importSessions,
            ExportFileStorage fileStorage,
            ColumnAutoDetector columnAutoDetector,
            CsvTransactionReader csvReader,
            ErrorReportCsvWriter errorReportWriter,
            AccountQueryService accountQueries,
            AccountCommandService accountCommands,
            CategoryQueryService categoryQueries,
            CategoryCommandService categoryCommands,
            TransactionCommands transactionCommands,
            ObjectMapper objectMapper) {
        this.importSessions = importSessions;
        this.fileStorage = fileStorage;
        this.columnAutoDetector = columnAutoDetector;
        this.csvReader = csvReader;
        this.errorReportWriter = errorReportWriter;
        this.accountQueries = accountQueries;
        this.accountCommands = accountCommands;
        this.categoryQueries = categoryQueries;
        this.categoryCommands = categoryCommands;
        this.transactionCommands = transactionCommands;
        this.objectMapper = objectMapper;
    }

    /**
     * Uploads raw CSV bytes, detects encoding and delimiters, suggests mappings, and creates a
     * preview session.
     */
    @Transactional
    public UploadPreviewResult uploadAndPreview(UUID userId, String filename, byte[] fileBytes) {
        if (fileBytes == null || fileBytes.length == 0) {
            throw new IllegalArgumentException("File content cannot be empty");
        }

        UUID sessionId = UuidGenerator.nextUuid();
        String sha256 = computeSha256(fileBytes);

        // Step 1: Detect encoding, delimiter, headers, sample rows, and suggested mappings
        DetectionResult detection = columnAutoDetector.detect(fileBytes);

        // Step 2: Persist raw payload bytes for subsequent commit execution
        Path rawPath = fileStorage.resolvePath(sessionId, "payload.csv");
        try (OutputStream os = fileStorage.openOutputStream(rawPath)) {
            os.write(fileBytes);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to persist uploaded CSV payload", ex);
        }

        // Step 3: Create and save the CsvImportSession aggregate
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusHours(DEFAULT_TTL_HOURS);

        String mappingJson = serializeMapping(detection.suggestedMapping());
        String previewJson = serializeJson(detection.previewRows());

        CsvImportSession session =
                new CsvImportSession(
                        sessionId,
                        userId,
                        filename != null ? filename : "imported.csv",
                        sha256,
                        detection.encoding(),
                        detection.delimiter(),
                        mappingJson,
                        previewJson,
                        rawPath.toString(),
                        detection.estimatedTotalRows(),
                        null,
                        null,
                        UnmatchedFieldStrategy.STRICT,
                        CsvImportStatus.PREVIEWING,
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
                detection.encoding(),
                String.valueOf(detection.delimiter()),
                detection.headers(),
                detection.suggestedMapping(),
                detection.previewRows(),
                detection.estimatedTotalRows());
    }

    /** Updates column mapping, unmatched strategy, and fallback default account/category. */
    @Transactional
    public CsvImportSession updateMapping(
            UUID userId,
            UUID sessionId,
            CsvColumnMapping mapping,
            UnmatchedFieldStrategy strategy,
            UUID fallbackAccountId,
            UUID fallbackCategoryId) {

        CsvImportSession session =
                importSessions
                        .findByIdAndUserId(sessionId, userId)
                        .orElseThrow(() -> new NotFoundException("Import session not found"));

        if (session.status() == CsvImportStatus.COMMITTED) {
            throw new IllegalStateException("Session is already committed");
        }

        String mappingJson = serializeMapping(mapping);
        CsvImportSession updated =
                session.withMapping(mappingJson, strategy, fallbackAccountId, fallbackCategoryId);

        return importSessions.save(updated);
    }

    /**
     * Parses the uploaded CSV payload, records valid rows in Ledger transactions within a single
     * transaction, and collects row-level failures into an optional error report.
     *
     * <p>When {@code unmatchedStrategy} is {@code AUTO_CREATE}, missing accounts and categories are
     * created via {@link AccountCommandService#createAccount} and {@link CategoryCommandService} and
     * exceptions from reference creation or payload reading propagate and roll back the session
     * transaction. Failures thrown while recording individual Ledger entries or transfers are caught
     * and recorded in {@code invalidRows}. Generating {@code error_report.csv} is best effort: if
     * writing the report fails, commit completion proceeds with {@code hasErrorReport=false}.
     */
    @Transactional
    public CommitResult commitImport(UUID userId, UUID sessionId) {
        CsvImportSession session =
                importSessions
                        .findByIdAndUserId(sessionId, userId)
                        .orElseThrow(() -> new NotFoundException("Import session not found"));

        if (session.status() == CsvImportStatus.COMMITTED) {
            throw new IllegalStateException("Import session is already committed");
        }

        // Step 1: Read and parse uploaded CSV payload
        byte[] fileBytes = loadRawPayload(sessionId, session.rawPayloadPath());
        CsvColumnMapping mapping = deserializeMapping(session.columnMappingJson());
        Charset charset = Charset.forName(session.detectedEncoding());
        List<ParsedRow> allRows =
                csvReader.parse(
                        fileBytes, charset, session.detectedDelimiter(), mapping, columnAutoDetector);

        // Step 2: Load existing accounts and categories for name resolution
        Map<String, UUID> accountsByName = loadAccountsByName(userId);
        Map<String, UUID> categoriesByName = loadCategoriesByName(userId);
        UUID fallbackAccount = session.targetAccountId();
        if (fallbackAccount == null && !accountsByName.isEmpty()) {
            fallbackAccount = accountsByName.values().iterator().next();
        }

        // Step 3: Resolve references, record valid rows in Ledger, and collect rejected rows
        List<ParsedRow> validRows = new ArrayList<>();
        List<ParsedRow> invalidRows = new ArrayList<>();
        for (ParsedRow row : allRows) {
            commitSingleRow(
                    userId,
                    sessionId,
                    session,
                    row,
                    accountsByName,
                    categoriesByName,
                    fallbackAccount,
                    validRows,
                    invalidRows);
        }

        // Step 4: Write error report if needed and finalize session state
        String errorReportPath = writeErrorReportIfNeeded(sessionId, invalidRows);
        CsvImportSession completed =
                session.markCommitted(
                        validRows.size(),
                        invalidRows.size(),
                        validRows.size(),
                        invalidRows.size(),
                        errorReportPath);
        importSessions.save(completed);

        return new CommitResult(
                sessionId, validRows.size(), invalidRows.size(), errorReportPath != null);
    }

    private byte[] loadRawPayload(UUID sessionId, String rawPayloadPath) {
        try (InputStream is = fileStorage.openInputStream(rawPayloadPath)) {
            return is.readAllBytes();
        } catch (Exception ex) {
            throw new IllegalStateException(
                    "Could not read uploaded payload for session: " + sessionId, ex);
        }
    }

    private Map<String, UUID> loadAccountsByName(UUID userId) {
        return accountQueries.listByUser(new ListAccountsQuery(userId)).stream()
                .collect(
                        Collectors.toMap(
                                a -> a.name().trim().toLowerCase(),
                                AccountQueryService.AccountResult::id,
                                (e1, e2) -> e1));
    }

    private Map<String, UUID> loadCategoriesByName(UUID userId) {
        return categoryQueries.listByUser(new ListCategoriesQuery(userId)).stream()
                .collect(
                        Collectors.toMap(
                                c -> c.name().trim().toLowerCase(),
                                CategoryResult::id,
                                (e1, e2) -> e1));
    }

    private void commitSingleRow(
            UUID userId,
            UUID sessionId,
            CsvImportSession session,
            ParsedRow row,
            Map<String, UUID> accountsByName,
            Map<String, UUID> categoriesByName,
            UUID fallbackAccount,
            List<ParsedRow> validRows,
            List<ParsedRow> invalidRows) {
        if (!row.isValid()) {
            invalidRows.add(row);
            return;
        }

        UUID accountId =
                resolveSourceAccountId(
                        userId, session, row, accountsByName, fallbackAccount, invalidRows);
        if (accountId == null) {
            return;
        }

        UUID toAccountId = null;
        if (row.type() == TransactionType.TRANSFER) {
            toAccountId = resolveTransferTargetAccountId(userId, session, row, accountsByName, invalidRows);
            if (toAccountId == null) {
                return;
            }
        }

        UUID categoryId =
                resolveCategoryId(userId, session, row, categoriesByName, invalidRows);
        if (categoryId == null
                && row.type() != TransactionType.TRANSFER
                && row.categoryName() != null
                && !row.categoryName().isBlank()) {
            return;
        }

        String commandKey =
                "csv-import-" + sessionId + "-" + row.rowIndex() + "-" + UuidGenerator.nextUuid();
        try {
            recordLedgerRow(userId, commandKey, accountId, toAccountId, categoryId, row);
            validRows.add(row);
        } catch (Exception ex) {
            invalidRows.add(invalidRow(row, "ledger_error: " + ex.getMessage()));
        }
    }

    /**
     * Resolves the source account ID for {@code row}, falling back to {@code fallbackAccount} when
     * the account name is blank or missing after lookup. When {@code unmatchedStrategy} is {@code
     * AUTO_CREATE}, creates the account via {@link AccountCommandService#createAccount} and stores
     * it in {@code accountsByName}. Returns {@code null} and appends a validation failure to {@code
     * invalidRows} when no account can be resolved.
     */
    private UUID resolveSourceAccountId(
            UUID userId,
            CsvImportSession session,
            ParsedRow row,
            Map<String, UUID> accountsByName,
            UUID fallbackAccount,
            List<ParsedRow> invalidRows) {
        if (row.accountName() == null || row.accountName().isBlank()) {
            if (fallbackAccount == null) {
                invalidRows.add(invalidRow(row, "missing_account"));
            }
            return fallbackAccount;
        }
        String normalized = row.accountName().trim().toLowerCase();
        UUID accountId = accountsByName.get(normalized);
        if (accountId != null) {
            return accountId;
        }
        if (session.unmatchedStrategy() == UnmatchedFieldStrategy.AUTO_CREATE) {
            var created =
                    accountCommands.createAccount(
                            new CreateAccountCommand(
                                    userId,
                                    row.accountName().trim(),
                                    AccountType.CASH,
                                    Currency.JPY,
                                    "wallet",
                                    "#0ea5e9",
                                    null));
            accountsByName.put(normalized, created.id());
            return created.id();
        }
        if (session.targetAccountId() != null) {
            return session.targetAccountId();
        }
        invalidRows.add(invalidRow(row, "account_not_found: '" + row.accountName() + "'"));
        return null;
    }

    /**
     * Resolves the destination account ID required for transfer rows. When {@code unmatchedStrategy}
     * is {@code AUTO_CREATE}, creates the destination account and caches it in {@code
     * accountsByName}. Returns {@code null} and appends a failure to {@code invalidRows} if the
     * target account name is blank or cannot be matched without auto-creation.
     */
    private UUID resolveTransferTargetAccountId(
            UUID userId,
            CsvImportSession session,
            ParsedRow row,
            Map<String, UUID> accountsByName,
            List<ParsedRow> invalidRows) {
        if (row.toAccountName() == null || row.toAccountName().isBlank()) {
            invalidRows.add(invalidRow(row, "transfer_missing_target_account"));
            return null;
        }
        String normalized = row.toAccountName().trim().toLowerCase();
        UUID toAccountId = accountsByName.get(normalized);
        if (toAccountId != null) {
            return toAccountId;
        }
        if (session.unmatchedStrategy() == UnmatchedFieldStrategy.AUTO_CREATE) {
            var created =
                    accountCommands.createAccount(
                            new CreateAccountCommand(
                                    userId,
                                    row.toAccountName().trim(),
                                    AccountType.CASH,
                                    Currency.JPY,
                                    "wallet",
                                    "#0ea5e9",
                                    null));
            accountsByName.put(normalized, created.id());
            return created.id();
        }
        invalidRows.add(
                invalidRow(row, "transfer_target_account_not_found: '" + row.toAccountName() + "'"));
        return null;
    }

    /**
     * Resolves a category ID for non-transfer rows, caching auto-created categories in {@code
     * categoriesByName}. Returns {@code null} as an accepted absence for transfer rows or blank
     * category names without modifying {@code invalidRows}; returns {@code null} and appends an
     * error to {@code invalidRows} only when a non-blank category fails lookup, cannot be
     * auto-created, and {@code session.targetCategoryId()} is unset.
     */
    private UUID resolveCategoryId(
            UUID userId,
            CsvImportSession session,
            ParsedRow row,
            Map<String, UUID> categoriesByName,
            List<ParsedRow> invalidRows) {
        if (row.type() == TransactionType.TRANSFER
                || row.categoryName() == null
                || row.categoryName().isBlank()) {
            return null;
        }
        String normalized = row.categoryName().trim().toLowerCase();
        UUID categoryId = categoriesByName.get(normalized);
        if (categoryId != null) {
            return categoryId;
        }
        if (session.unmatchedStrategy() == UnmatchedFieldStrategy.AUTO_CREATE) {
            CategoryType catType =
                    row.type() == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
            var created =
                    categoryCommands.create(
                            new CreateCategoryCommand(
                                    userId,
                                    row.categoryName().trim(),
                                    catType,
                                    null,
                                    DEFAULT_CATEGORY_SORT_ORDER,
                                    DEFAULT_CATEGORY_ICON,
                                    DEFAULT_CATEGORY_COLOR));
            categoriesByName.put(normalized, created.id());
            return created.id();
        }
        if (session.targetCategoryId() != null) {
            return session.targetCategoryId();
        }
        invalidRows.add(invalidRow(row, "category_not_found: '" + row.categoryName() + "'"));
        return null;
    }

    private void recordLedgerRow(
            UUID userId,
            String commandKey,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            ParsedRow row) {
        if (row.type() == TransactionType.TRANSFER) {
            transactionCommands.recordTransfer(
                    new RecordTransferCommand(
                            userId,
                            commandKey,
                            accountId,
                            toAccountId,
                            row.amount(),
                            row.txnDate(),
                            row.note()));
            return;
        }
        transactionCommands.recordEntry(
                new RecordEntryCommand(
                        userId,
                        commandKey,
                        accountId,
                        categoryId,
                        row.type(),
                        row.amount(),
                        Currency.JPY,
                        row.txnDate(),
                        row.note()));
    }

    private String writeErrorReportIfNeeded(UUID sessionId, List<ParsedRow> invalidRows) {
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

    private ParsedRow invalidRow(ParsedRow row, String reason) {
        return new ParsedRow(
                row.rowIndex(),
                row.txnDate(),
                row.amount(),
                row.type(),
                row.accountName(),
                row.toAccountName(),
                row.categoryName(),
                row.counterparty(),
                row.note(),
                row.rawLine(),
                false,
                reason);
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
            return "[]";
        }
    }

    /**
     * Serializes a {@link CsvColumnMapping} into a JSON object keyed by mapping property names
     * ({@code txnDateColumn}, {@code amountColumn}, etc.), falling back to {@code "{}"} when
     * {@code m} is null or serialization fails.
     */
    private String serializeMapping(CsvColumnMapping m) {
        if (m == null) return "{}";
        java.util.Map<String, String> map = new java.util.HashMap<>();
        map.put("txnDateColumn", m.txnDateColumn());
        map.put("amountColumn", m.amountColumn());
        map.put("incomeAmountColumn", m.incomeAmountColumn());
        map.put("expenseAmountColumn", m.expenseAmountColumn());
        map.put("typeColumn", m.typeColumn());
        map.put("accountColumn", m.accountColumn());
        map.put("toAccountColumn", m.toAccountColumn());
        map.put("categoryColumn", m.categoryColumn());
        map.put("counterpartyColumn", m.counterpartyColumn());
        map.put("noteColumn", m.noteColumn());
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private CsvColumnMapping deserializeMapping(String json) {
        if (json == null || json.isBlank()) {
            return CsvColumnMapping.empty();
        }
        try {
            java.util.Map<String, String> map =
                    objectMapper.readValue(json, new TypeReference<java.util.Map<String, String>>() {});
            return new CsvColumnMapping(
                    map.get("txnDateColumn"),
                    map.get("amountColumn"),
                    map.get("incomeAmountColumn"),
                    map.get("expenseAmountColumn"),
                    map.get("typeColumn"),
                    map.get("accountColumn"),
                    map.get("toAccountColumn"),
                    map.get("categoryColumn"),
                    map.get("counterpartyColumn"),
                    map.get("noteColumn"));
        } catch (Exception ex) {
            return CsvColumnMapping.empty();
        }
    }

    /** Carries initial upload detection and sample data preview. */
    public record UploadPreviewResult(
            UUID sessionId,
            String detectedEncoding,
            String detectedDelimiter,
            List<String> headers,
            CsvColumnMapping suggestedMapping,
            List<List<String>> previewRows,
            int estimatedTotalRows) {}

    /** Carries final commit outcome statistics. */
    public record CommitResult(
            UUID sessionId, int importedCount, int errorCount, boolean errorReportAvailable) {}
}
