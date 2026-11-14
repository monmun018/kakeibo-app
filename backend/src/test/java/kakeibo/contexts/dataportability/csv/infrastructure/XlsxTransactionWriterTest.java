package kakeibo.contexts.dataportability.csv.infrastructure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.ListTransactionsQuery;
import kakeibo.contexts.ledger.transaction.application.PageResult;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.application.TransactionReadItem;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class XlsxTransactionWriterTest {

    private static final int EXPECTED_SHEET_COUNT = 2;
    private static final int DATE_COLUMN = 0;
    private static final int TYPE_COLUMN = 1;
    private static final int AMOUNT_COLUMN = 2;
    private static final int FROM_ACCOUNT_COLUMN = 4;
    private static final int TO_ACCOUNT_COLUMN = 5;
    private static final int ORIGIN_KIND_COLUMN = 10;
    private static final int ORIGIN_ACCOUNT_COLUMN = 11;
    private static final int ORIGIN_DIRECTION_COLUMN = 12;
    private static final int EXCLUDED_FROM_REPORTS_COLUMN = 13;

    @Test
    @DisplayName("Should write XLSX workbook with Transactions sheet and Metadata sheet")
    void shouldWriteXlsxWorkbookWithTwoSheets() throws Exception {
        TransactionQueryService queryService = mock(TransactionQueryService.class);

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID toAccountId = UUID.randomUUID();

        TransactionReadItem transferItem =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.TRANSFER,
                        BigDecimal.valueOf(50000),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 2),
                        accountId,
                        toAccountId,
                        null,
                        null,
                        "ATM withdrawal",
                        "posted");

        when(queryService.list(any()))
                .thenReturn(new PageResult<>(List.of(transferItem), 0, 500, 1))
                .thenReturn(new PageResult<>(List.of(), 1, 500, 1));

        Map<UUID, String> accounts = Map.of(accountId, "Bank Account", toAccountId, "Wallet");
        Map<UUID, String> categories = Map.of();

        XlsxTransactionWriter writer = new XlsxTransactionWriter();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        ListTransactionsQuery query =
                new ListTransactionsQuery(userId, null, null, null, null, null, null, 0, 500);
        int written = writer.write(query, accounts, categories, queryService, outputStream);

        assertThat(written).isEqualTo(1);

        // Read back with standard XSSFWorkbook
        try (XSSFWorkbook workbook =
                new XSSFWorkbook(new ByteArrayInputStream(outputStream.toByteArray()))) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(EXPECTED_SHEET_COUNT);

            XSSFSheet txSheet = workbook.getSheet("Transactions");
            assertThat(txSheet).isNotNull();

            XSSFRow headerRow = txSheet.getRow(0);
            assertThat(headerRow.getCell(DATE_COLUMN).getStringCellValue()).isEqualTo("Date");
            assertThat(headerRow.getCell(TYPE_COLUMN).getStringCellValue()).isEqualTo("Type");
            assertThat(headerRow.getCell(AMOUNT_COLUMN).getStringCellValue()).isEqualTo("Amount");
            assertThat(headerRow.getCell(ORIGIN_KIND_COLUMN).getStringCellValue())
                    .isEqualTo("Origin Kind");
            assertThat(headerRow.getCell(ORIGIN_ACCOUNT_COLUMN).getStringCellValue())
                    .isEqualTo("Origin Account");
            assertThat(headerRow.getCell(ORIGIN_DIRECTION_COLUMN).getStringCellValue())
                    .isEqualTo("Origin Direction");
            assertThat(headerRow.getCell(EXCLUDED_FROM_REPORTS_COLUMN).getStringCellValue())
                    .isEqualTo("Excluded From Reports");

            XSSFRow dataRow = txSheet.getRow(1);
            assertThat(dataRow.getCell(DATE_COLUMN).getStringCellValue()).isEqualTo("2026-08-02");
            assertThat(dataRow.getCell(TYPE_COLUMN).getStringCellValue()).isEqualTo("transfer");
            assertThat(dataRow.getCell(AMOUNT_COLUMN).getNumericCellValue()).isEqualTo(50000.0);
            assertThat(dataRow.getCell(FROM_ACCOUNT_COLUMN).getStringCellValue())
                    .isEqualTo("Bank Account");
            assertThat(dataRow.getCell(TO_ACCOUNT_COLUMN).getStringCellValue()).isEqualTo("Wallet");
            assertThat(dataRow.getCell(EXCLUDED_FROM_REPORTS_COLUMN).getStringCellValue())
                    .isEqualTo("false");

            XSSFSheet metaSheet = workbook.getSheet("Metadata");
            assertThat(metaSheet).isNotNull();
            assertThat(metaSheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Exported At");
        }
    }

    @Test
    @DisplayName(
            "Should write converted deletion transfer to XLSX with origin metadata and excluded from reporting true")
    void shouldWriteConvertedTransferToXlsx() throws Exception {
        TransactionQueryService queryService = mock(TransactionQueryService.class);

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        TransactionReadItem convertedItem =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(2500),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 10),
                        accountId,
                        null,
                        null,
                        null,
                        "Transfer preservation",
                        "posted",
                        null,
                        "account_deletion_transfer",
                        UUID.randomUUID(),
                        "Deleted Cash Wallet",
                        "OUTGOING",
                        UUID.randomUUID(),
                        OffsetDateTime.now());

        when(queryService.list(any()))
                .thenReturn(new PageResult<>(List.of(convertedItem), 0, 500, 1))
                .thenReturn(new PageResult<>(List.of(), 1, 500, 1));

        Map<UUID, String> accounts = Map.of(accountId, "Primary Checking");
        Map<UUID, String> categories = Map.of();

        XlsxTransactionWriter writer = new XlsxTransactionWriter();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        ListTransactionsQuery query =
                new ListTransactionsQuery(userId, null, null, null, null, null, null, 0, 500);
        int written = writer.write(query, accounts, categories, queryService, outputStream);

        assertThat(written).isEqualTo(1);

        try (XSSFWorkbook workbook =
                new XSSFWorkbook(new ByteArrayInputStream(outputStream.toByteArray()))) {
            XSSFSheet txSheet = workbook.getSheet("Transactions");
            XSSFRow row = txSheet.getRow(1);
            assertThat(row.getCell(10).getStringCellValue()).isEqualTo("account_deletion_transfer");
            assertThat(row.getCell(11).getStringCellValue()).isEqualTo("Deleted Cash Wallet");
            assertThat(row.getCell(12).getStringCellValue()).isEqualTo("OUTGOING");
            assertThat(row.getCell(13).getStringCellValue()).isEqualTo("true");
        }
    }

    @Test
    @DisplayName("Should preserve search query across paginated batches")
    void shouldPreserveSearchQueryAcrossPaginatedBatches() throws Exception {
        TransactionQueryService queryService = mock(TransactionQueryService.class);

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        TransactionReadItem item1 =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(1500),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 2),
                        accountId,
                        null,
                        null,
                        "7-Eleven",
                        "coffee",
                        "posted");

        ListTransactionsQuery expectedPage0 =
                new ListTransactionsQuery(userId, null, null, null, null, null, "coffee", 0, 500);
        ListTransactionsQuery expectedPage1 =
                new ListTransactionsQuery(userId, null, null, null, null, null, "coffee", 1, 500);

        List<TransactionReadItem> items500 = Collections.nCopies(500, item1);

        when(queryService.list(expectedPage0)).thenReturn(new PageResult<>(items500, 0, 500, 501));
        when(queryService.list(expectedPage1)).thenReturn(new PageResult<>(List.of(), 1, 500, 501));

        XlsxTransactionWriter writer = new XlsxTransactionWriter();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        ListTransactionsQuery initialQuery =
                new ListTransactionsQuery(userId, null, null, null, null, null, "coffee", 0, 500);

        int written = writer.write(initialQuery, Map.of(), Map.of(), queryService, outputStream);

        assertThat(written).isEqualTo(500);
        Mockito.verify(queryService).list(expectedPage0);
        Mockito.verify(queryService).list(expectedPage1);
    }
}
