package kakeibo.contexts.dataportability.csv.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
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
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Application service orchestrating CSV file upload, preview, mapping, and ledger commit. */
@Service
public class CsvImportCommandService {

  private static final int DEFAULT_TTL_HOURS = 24;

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

    UUID sessionId = UUID.randomUUID();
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
   * Commits valid transaction rows to the Ledger and isolates invalid rows into an Error Report.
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

    // Step 1: Read raw CSV payload bytes
    byte[] fileBytes;
    try (InputStream is = fileStorage.openInputStream(session.rawPayloadPath())) {
      fileBytes = is.readAllBytes();
    } catch (Exception ex) {
      throw new IllegalStateException(
          "Could not read uploaded payload for session: " + sessionId, ex);
    }

    CsvColumnMapping mapping = deserializeMapping(session.columnMappingJson());
    Charset charset = Charset.forName(session.detectedEncoding());

    // Step 2: Parse all rows
    List<ParsedRow> allRows =
        csvReader.parse(
            fileBytes, charset, session.detectedDelimiter(), mapping, columnAutoDetector);

    // Step 3: Load existing accounts and categories for name resolution
    Map<String, UUID> accountsByName =
        accountQueries.listByUser(new ListAccountsQuery(userId)).stream()
            .collect(
                Collectors.toMap(
                    a -> a.name().trim().toLowerCase(),
                    AccountQueryService.AccountResult::id,
                    (e1, e2) -> e1));

    Map<String, UUID> categoriesByName =
        categoryQueries.listByUser(new ListCategoriesQuery(userId)).stream()
            .collect(
                Collectors.toMap(
                    c -> c.name().trim().toLowerCase(), CategoryResult::id, (e1, e2) -> e1));

    // Resolve primary fallback account if user has accounts
    UUID fallbackAccount = session.targetAccountId();
    if (fallbackAccount == null && !accountsByName.isEmpty()) {
      fallbackAccount = accountsByName.values().iterator().next();
    }

    List<ParsedRow> validRows = new ArrayList<>();
    List<ParsedRow> invalidRows = new ArrayList<>();

    // Step 4: Validate rows against domain accounts and categories
    for (ParsedRow row : allRows) {
      if (!row.isValid()) {
        invalidRows.add(row);
        continue;
      }

      UUID accountId = null;
      if (row.accountName() != null && !row.accountName().isBlank()) {
        accountId = accountsByName.get(row.accountName().trim().toLowerCase());
        if (accountId == null) {
          if (session.unmatchedStrategy() == UnmatchedFieldStrategy.AUTO_CREATE) {
            var created =
                accountCommands.create(
                    new CreateAccountCommand(
                        userId,
                        row.accountName().trim(),
                        AccountType.CASH,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        null));
            accountId = created.id();
            accountsByName.put(row.accountName().trim().toLowerCase(), accountId);
          } else if (session.targetAccountId() != null) {
            accountId = session.targetAccountId();
          } else {
            invalidRows.add(
                new ParsedRow(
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
                    "account_not_found: '" + row.accountName() + "'"));
            continue;
          }
        }
      } else {
        accountId = fallbackAccount;
        if (accountId == null) {
          invalidRows.add(
              new ParsedRow(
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
                  "missing_account"));
          continue;
        }
      }

      UUID toAccountId = null;
      if (row.type() == TransactionType.TRANSFER) {
        if (row.toAccountName() != null && !row.toAccountName().isBlank()) {
          toAccountId = accountsByName.get(row.toAccountName().trim().toLowerCase());
          if (toAccountId == null) {
            if (session.unmatchedStrategy() == UnmatchedFieldStrategy.AUTO_CREATE) {
              var created =
                  accountCommands.create(
                      new CreateAccountCommand(
                          userId,
                          row.toAccountName().trim(),
                          AccountType.CASH,
                          Currency.JPY,
                          "wallet",
                          "#0ea5e9",
                          null));
              toAccountId = created.id();
              accountsByName.put(row.toAccountName().trim().toLowerCase(), toAccountId);
            } else {
              invalidRows.add(
                  new ParsedRow(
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
                      "transfer_target_account_not_found: '" + row.toAccountName() + "'"));
              continue;
            }
          }
        } else {
          invalidRows.add(
              new ParsedRow(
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
                  "transfer_missing_target_account"));
          continue;
        }
      }

      UUID categoryId = null;
      if (row.type() != TransactionType.TRANSFER
          && row.categoryName() != null
          && !row.categoryName().isBlank()) {
        categoryId = categoriesByName.get(row.categoryName().trim().toLowerCase());
        if (categoryId == null) {
          if (session.unmatchedStrategy() == UnmatchedFieldStrategy.AUTO_CREATE) {
            CategoryType catType =
                row.type() == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
            var created =
                categoryCommands.create(
                    new CreateCategoryCommand(
                        userId, row.categoryName().trim(), catType, null, 0, "dots", "#9ca3af"));
            categoryId = created.id();
            categoriesByName.put(row.categoryName().trim().toLowerCase(), categoryId);
          } else if (session.targetCategoryId() != null) {
            categoryId = session.targetCategoryId();
          } else {
            invalidRows.add(
                new ParsedRow(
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
                    "category_not_found: '" + row.categoryName() + "'"));
            continue;
          }
        }
      }

      // Step 5: Commit valid row to Ledger
      String commandKey =
          "csv-import-"
              + sessionId
              + "-"
              + row.rowIndex()
              + "-"
              + UuidCreator.getTimeOrderedEpoch();
      try {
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
        } else {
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
        validRows.add(row);
      } catch (Exception ex) {
        invalidRows.add(
            new ParsedRow(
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
                "ledger_error: " + ex.getMessage()));
      }
    }

    // Step 6: Generate Error Report CSV if errors occurred
    String errorReportPath = null;
    if (!invalidRows.isEmpty()) {
      Path errorPath = fileStorage.resolvePath(sessionId, "error_report.csv");
      try (OutputStream os = fileStorage.openOutputStream(errorPath)) {
        errorReportWriter.write(invalidRows, os);
        errorReportPath = errorPath.toString();
      } catch (Exception ex) {
        // Ignored error writing
      }
    }

    // Step 7: Update session state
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
          objectMapper.readValue(
              json,
              new com.fasterxml.jackson.core.type.TypeReference<
                  java.util.Map<String, String>>() {});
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
