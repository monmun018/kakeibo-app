package kakeibo.contexts.dataportability.csv.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import kakeibo.contexts.dataportability.csv.application.CsvImportCommandService.CommitResult;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.csv.domain.CsvImportStatus;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvDocumentReader;
import kakeibo.contexts.dataportability.csv.infrastructure.ErrorReportCsvWriter;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.KakeiboExportCsvAdapter;
import kakeibo.contexts.dataportability.csv.infrastructure.preset.PayPayCsvAdapter;
import kakeibo.contexts.dataportability.shared.infrastructure.ExportFileStorage;
import kakeibo.contexts.ledger.account.application.AccountCommandService;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.contexts.ledger.account.application.AccountQueryService.ListAccountsQuery;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.category.application.CategoryQueryService;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionDuplicateChecker;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class CsvImportCommandServiceTest {

    private CsvImportSessionRepository importSessions;
    private ExportFileStorage fileStorage;
    private CsvDocumentReader documentReader;
    private PayPayCsvAdapter payPayAdapter;
    private KakeiboExportCsvAdapter kakeiboExportAdapter;
    private CsvPresetRegistry presetRegistry;
    private ErrorReportCsvWriter errorReportWriter;
    private AccountQueryService accountQueries;
    private AccountCommandService accountCommands;
    private CategoryQueryService categoryQueries;
    private ImportedTransactionDuplicateChecker duplicateChecker;
    private TransactionCommands transactionCommands;
    private ObjectMapper objectMapper;
    private CsvImportCommandService commandService;

    @BeforeEach
    void setUp() {
        importSessions = mock(CsvImportSessionRepository.class);
        fileStorage = mock(ExportFileStorage.class);
        documentReader = new CsvDocumentReader();
        objectMapper = new ObjectMapper();
        payPayAdapter = new PayPayCsvAdapter(objectMapper);
        kakeiboExportAdapter = new KakeiboExportCsvAdapter();
        presetRegistry = new CsvPresetRegistry(List.of(payPayAdapter, kakeiboExportAdapter));
        errorReportWriter = new ErrorReportCsvWriter();
        accountQueries = mock(AccountQueryService.class);
        accountCommands = mock(AccountCommandService.class);
        categoryQueries = mock(CategoryQueryService.class);
        duplicateChecker = mock(ImportedTransactionDuplicateChecker.class);
        transactionCommands = mock(TransactionCommands.class);

        commandService =
                new CsvImportCommandService(
                        importSessions,
                        fileStorage,
                        documentReader,
                        presetRegistry,
                        payPayAdapter,
                        kakeiboExportAdapter,
                        errorReportWriter,
                        accountQueries,
                        accountCommands,
                        categoryQueries,
                        duplicateChecker,
                        transactionCommands,
                        objectMapper);
    }

    @Test
    @DisplayName("Commits PayPay rows in SINGLE_ACCOUNT mode, tracks filtered/error counts, and isolates error report")
    void commitsPayPaySingleAccountAndIsolatesErrors() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        String csvContent =
                "Date & Time,Amount Outgoing (Yen),Amount Incoming (Yen),Transaction Type,Business Name,Method,Transaction ID\n"
                        + "2026/10/01 09:15:30,\"1,500\",-,Payment,Sample Cafe,PayPay Balance,TX_1\n"
                        + "2026/10/02 10:00:00,-,\"2,000\",Top-Up,PayPay,Credit VISA 9999,TX_2\n"
                        + "bad-date,500,-,Payment,Bad Shop,PayPay Balance,TX_3\n";
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);

        CsvImportSession session =
                new CsvImportSession(
                        sessionId,
                        userId,
                        "paypay.csv",
                        "sha256",
                        "UTF-8",
                        ',',
                        "PAYPAY",
                        1,
                        "{\"accountMode\":\"SINGLE_ACCOUNT\",\"includePointTransactions\":false}",
                        "[]",
                        "/tmp/paypay.csv",
                        3,
                        null,
                        null,
                        UnmatchedFieldStrategy.STRICT,
                        CsvImportStatus.MAPPED,
                        0,
                        0,
                        0,
                        0,
                        null,
                        accountId,
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now().plusHours(24));

        when(importSessions.findByIdAndUserIdForUpdate(sessionId, userId))
                .thenReturn(Optional.of(session));
        when(fileStorage.openInputStream("/tmp/paypay.csv"))
                .thenReturn(new ByteArrayInputStream(csvBytes));
        when(fileStorage.resolvePath(sessionId, "error_report.csv"))
                .thenReturn(Path.of("/tmp/error_report.csv"));

        ByteArrayOutputStream errorReportStream = new ByteArrayOutputStream();
        when(fileStorage.openOutputStream(Path.of("/tmp/error_report.csv")))
                .thenReturn(errorReportStream);

        when(accountQueries.listByUser(new ListAccountsQuery(userId)))
                .thenReturn(
                        List.of(
                                new AccountResult(
                                        accountId,
                                        userId,
                                        "PayPay Balance",
                                        AccountType.EWALLET,
                                        Currency.JPY,
                                        "wallet",
                                        "#ef4444",
                                        BigDecimal.ZERO,
                                        LocalDate.now(),
                                        BigDecimal.ZERO,
                                        OffsetDateTime.now(),
                                        OffsetDateTime.now(),
                                        AccountProvider.PAYPAY,
                                        null)));
        when(duplicateChecker.hasIdempotencyKey(eq(userId), any())).thenReturn(false);

        CommitResult result = commandService.commitImport(userId, sessionId);

        assertThat(result.importedCount()).isEqualTo(1);
        assertThat(result.filteredCount()).isEqualTo(1);
        assertThat(result.duplicateCount()).isEqualTo(0);
        assertThat(result.errorCount()).isEqualTo(1);
        assertThat(result.errorReportAvailable()).isTrue();

        ArgumentCaptor<RecordImportedTransactionCommand> cmdCaptor =
                ArgumentCaptor.forClass(RecordImportedTransactionCommand.class);
        verify(transactionCommands).recordImportedTransaction(cmdCaptor.capture());
        assertThat(cmdCaptor.getValue().counterpartyName()).isEqualTo("Sample Cafe");
        assertThat(cmdCaptor.getValue().note()).isNull();
        assertThat(cmdCaptor.getValue().source().provider()).isEqualTo("paypay");
        assertThat(cmdCaptor.getValue().source().importSessionId()).isNull();

        String report = errorReportStream.toString(StandardCharsets.UTF_8);
        assertThat(report).contains("invalid_date");
        assertThat(report).doesNotContain("filtered_top_up");
    }

    @Test
    @DisplayName("Flags ambiguous duplicate keys within the same PayPay file before writing")
    void flagsAmbiguousDuplicateKeysInSameFile() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        String csvContent =
                "Date & Time,Amount Outgoing (Yen),Amount Incoming (Yen),Transaction Type,Business Name,Method,Transaction ID\n"
                        + "2026/10/01 09:15:30,500,-,Payment,Shop,PayPay Balance,DUP_ID\n"
                        + "2026/10/01 09:15:30,500,-,Payment,Shop,Credit VISA 9999,DUP_ID\n";
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);

        CsvImportSession session =
                new CsvImportSession(
                        sessionId,
                        userId,
                        "dup.csv",
                        "sha256",
                        "UTF-8",
                        ',',
                        "PAYPAY",
                        1,
                        "{\"accountMode\":\"SINGLE_ACCOUNT\",\"includePointTransactions\":false}",
                        "[]",
                        "/tmp/dup.csv",
                        2,
                        null,
                        null,
                        UnmatchedFieldStrategy.STRICT,
                        CsvImportStatus.MAPPED,
                        0,
                        0,
                        0,
                        0,
                        null,
                        accountId,
                        null,
                        OffsetDateTime.now(),
                        OffsetDateTime.now().plusHours(24));

        when(importSessions.findByIdAndUserIdForUpdate(sessionId, userId))
                .thenReturn(Optional.of(session));
        when(fileStorage.openInputStream("/tmp/dup.csv"))
                .thenReturn(new ByteArrayInputStream(csvBytes));
        when(fileStorage.resolvePath(sessionId, "error_report.csv"))
                .thenReturn(Path.of("/tmp/dup_err.csv"));
        ByteArrayOutputStream errorReportStream = new ByteArrayOutputStream();
        when(fileStorage.openOutputStream(Path.of("/tmp/dup_err.csv")))
                .thenReturn(errorReportStream);
        when(accountQueries.listByUser(new ListAccountsQuery(userId)))
                .thenReturn(
                        List.of(
                                new AccountResult(
                                        accountId,
                                        userId,
                                        "Wallet",
                                        AccountType.EWALLET,
                                        Currency.JPY,
                                        "wallet",
                                        "#ef4444",
                                        BigDecimal.ZERO,
                                        LocalDate.now(),
                                        BigDecimal.ZERO,
                                        OffsetDateTime.now(),
                                        OffsetDateTime.now(),
                                        AccountProvider.PAYPAY,
                                        null)));

        CommitResult result = commandService.commitImport(userId, sessionId);

        assertThat(result.importedCount()).isEqualTo(0);
        assertThat(result.errorCount()).isEqualTo(2);
        verify(transactionCommands, never()).recordImportedTransaction(any());
        assertThat(errorReportStream.toString(StandardCharsets.UTF_8))
                .contains("ambiguous_paypay_row_identity");
    }

    @Test
    @DisplayName("Rejects legacy session configuration and commit with CsvSessionReuploadRequiredException")
    void rejectsLegacySessionConfigureAndCommit() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        CsvImportSession legacySession =
                new CsvImportSession(
                        sessionId,
                        userId,
                        "old.csv",
                        "sha",
                        "UTF-8",
                        ',',
                        null,
                        null,
                        "{}",
                        "[]",
                        "/tmp/old.csv",
                        1,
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
                        OffsetDateTime.now(),
                        OffsetDateTime.now().plusHours(24));

        when(importSessions.findByIdAndUserIdForUpdate(sessionId, userId))
                .thenReturn(Optional.of(legacySession));

        assertThatThrownBy(
                        () ->
                                commandService.configureSession(
                                        userId,
                                        sessionId,
                                        Map.of(),
                                        UnmatchedFieldStrategy.STRICT,
                                        null))
                .isInstanceOf(CsvSessionReuploadRequiredException.class);
        assertThatThrownBy(() -> commandService.commitImport(userId, sessionId))
                .isInstanceOf(CsvSessionReuploadRequiredException.class);
    }
}
