package kakeibo.contexts.dataportability.csv.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.csv.domain.CsvImportStatus;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;
import kakeibo.contexts.dataportability.csv.infrastructure.ColumnAutoDetector;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionReader;
import kakeibo.contexts.dataportability.csv.infrastructure.ErrorReportCsvWriter;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.category.application.CategoryCommandService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.category.application.CategoryQueryService.CategoryResult;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommandResult;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class CsvImportCommandServiceTest {

    private CsvImportSessionRepository importSessions;
    private ExportFileStorage fileStorage;
    private ColumnAutoDetector columnAutoDetector;
    private CsvTransactionReader csvReader;
    private ErrorReportCsvWriter errorReportWriter;
    private AccountQueryService accountQueries;
    private AccountCommandService accountCommands;
    private CategoryQueryService categoryQueries;
    private CategoryCommandService categoryCommands;
    private TransactionCommands transactionCommands;
    private ObjectMapper objectMapper;
    private CsvImportCommandService commandService;

    @BeforeEach
    void setUp() {
        importSessions = mock(CsvImportSessionRepository.class);
        fileStorage = mock(ExportFileStorage.class);
        columnAutoDetector = new ColumnAutoDetector();
        csvReader = new CsvTransactionReader();
        errorReportWriter = new ErrorReportCsvWriter();
        accountQueries = mock(AccountQueryService.class);
        accountCommands = mock(AccountCommandService.class);
        categoryQueries = mock(CategoryQueryService.class);
        categoryCommands = mock(CategoryCommandService.class);
        transactionCommands = mock(TransactionCommands.class);
        objectMapper = new ObjectMapper();

        commandService =
                new CsvImportCommandService(
                        importSessions,
                        fileStorage,
                        columnAutoDetector,
                        csvReader,
                        errorReportWriter,
                        accountQueries,
                        accountCommands,
                        categoryQueries,
                        categoryCommands,
                        transactionCommands,
                        objectMapper);
    }

    @Test
    @DisplayName(
            "Should commit valid rows and generate error report for unknown category in STRICT mode")
    void shouldCommitValidRowsAndIsolateErrorsInStrictMode() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();

        String csvContent =
                "Date,Amount,Type,Account,Category,Note\n"
                        + "2026-08-01,1500,expense,Wallet,Food,Lunch\n"
                        + "2026-08-02,3000,expense,Wallet,UnknownCat,Books\n";

        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);

        CsvColumnMapping mapping =
                new CsvColumnMapping(
                        "Date",
                        "Amount",
                        null,
                        null,
                        "Type",
                        "Account",
                        null,
                        "Category",
                        null,
                        "Note");

        CsvImportSession session =
                new CsvImportSession(
                        sessionId,
                        userId,
                        "test.csv",
                        "sha256",
                        "UTF-8",
                        ',',
                        objectMapper.writeValueAsString(
                                Map.of(
                                        "txnDateColumn", "Date",
                                        "amountColumn", "Amount",
                                        "typeColumn", "Type",
                                        "accountColumn", "Account",
                                        "categoryColumn", "Category",
                                        "noteColumn", "Note")),
                        "[]",
                        "/tmp/test.csv",
                        2,
                        null,
                        null,
                        UnmatchedFieldStrategy.STRICT,
                        CsvImportStatus.PREVIEWING,
                        0,
                        0,
                        null,
                        null,
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now().plusDays(1));

        when(importSessions.findByIdAndUserId(sessionId, userId)).thenReturn(Optional.of(session));
        when(fileStorage.openInputStream("/tmp/test.csv"))
                .thenReturn(new ByteArrayInputStream(csvBytes));
        when(fileStorage.resolvePath(eq(sessionId), eq("error_report.csv")))
                .thenReturn(Path.of("/tmp/error_report.csv"));
        when(fileStorage.openOutputStream(any())).thenReturn(new ByteArrayOutputStream());

        when(accountQueries.listByUser(any()))
                .thenReturn(
                        List.of(
                                new AccountResult(
                                        accountId,
                                        userId,
                                        "Wallet",
                                        AccountType.CASH,
                                        Currency.JPY,
                                        "wallet",
                                        "#000",
                                        BigDecimal.ZERO,
                                        LocalDate.now(),
                                        BigDecimal.ZERO,
                                        OffsetDateTime.now(),
                                        OffsetDateTime.now())));

        when(categoryQueries.listByUser(any()))
                .thenReturn(
                        List.of(
                                new CategoryResult(
                                        categoryId, userId, "Food", CategoryType.EXPENSE, null, 1, "food", "#fff")));

        when(transactionCommands.recordEntry(any()))
                .thenReturn(new TransactionCommandResult(UUID.randomUUID(), "cmd-1", OffsetDateTime.now()));

        CsvImportCommandService.CommitResult result = commandService.commitImport(userId, sessionId);

        // 1 row valid (Food), 1 row error (UnknownCat)
        assertThat(result.importedCount()).isEqualTo(1);
        assertThat(result.errorCount()).isEqualTo(1);
        assertThat(result.errorReportAvailable()).isTrue();

        verify(transactionCommands).recordEntry(any(RecordEntryCommand.class));
        verify(importSessions).save(any(CsvImportSession.class));
    }
}
