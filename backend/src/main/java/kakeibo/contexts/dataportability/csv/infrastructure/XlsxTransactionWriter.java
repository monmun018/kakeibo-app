package kakeibo.contexts.dataportability.csv.infrastructure;

import java.io.IOException;
import java.io.OutputStream;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.ListTransactionsQuery;
import kakeibo.contexts.ledger.transaction.application.PageResult;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.application.TransactionReadItem;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

/** Writes transaction datasets into structured, styled Microsoft Excel (.xlsx) workbooks. */
@Component
public class XlsxTransactionWriter {

    private static final int BATCH_SIZE = 500;
    private static final int STREAM_WINDOW_SIZE = 100;
    private static final String[] HEADERS = {
        "Date",
        "Type",
        "Amount",
        "Currency",
        "Account",
        "Transfer To",
        "Category",
        "Counterparty",
        "Note",
        "Status",
        "Origin Kind",
        "Origin Account",
        "Origin Direction",
        "Excluded From Reports"
    };

    /**
     * Generates a two-sheet XLSX workbook containing transaction rows and metadata.
     *
     * @param query the transaction list query criteria
     * @param accountsById map of account IDs to account display names
     * @param categoriesById map of category IDs to category display names
     * @param transactionQueries the query service to fetch transaction batches
     * @param outputStream the stream to write XLSX bytes into
     * @return the total number of transaction rows written
     * @throws IOException if generating or writing the workbook fails
     */
    public int write(
            ListTransactionsQuery query,
            Map<UUID, String> accountsById,
            Map<UUID, String> categoriesById,
            TransactionQueryService transactionQueries,
            OutputStream outputStream)
            throws IOException {

        try (SXSSFWorkbook workbook = new SXSSFWorkbook(STREAM_WINDOW_SIZE)) {
            workbook.setCompressTempFiles(true);

            // Step 1: Create cell styles
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());

            CellStyle headerStyle = workbook.createCellStyle();
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.LEFT);

            CellStyle numberStyle = workbook.createCellStyle();
            numberStyle.setAlignment(HorizontalAlignment.RIGHT);

            // Step 2: Create "Transactions" sheet
            SXSSFSheet sheet = workbook.createSheet("Transactions");

            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(headerStyle);
            }

            // Step 3: Stream transaction data pages into rows
            int currentPage = 0;
            int totalWritten = 0;
            int rowIdx = 1;

            while (true) {
                ListTransactionsQuery pagedQuery =
                        new ListTransactionsQuery(
                                query.userId(),
                                query.from(),
                                query.to(),
                                query.accountId(),
                                query.categoryId(),
                                query.type(),
                                query.query(),
                                currentPage,
                                BATCH_SIZE);

                PageResult<TransactionReadItem> page = transactionQueries.list(pagedQuery);
                if (page.items().isEmpty()) {
                    break;
                }

                for (TransactionReadItem item : page.items()) {
                    Row row = sheet.createRow(rowIdx++);

                    String accountName =
                            item.accountId() != null ? accountsById.getOrDefault(item.accountId(), "") : "";
                    String toAccountName =
                            item.toAccountId() != null ? accountsById.getOrDefault(item.toAccountId(), "") : "";
                    String categoryName =
                            item.categoryId() != null ? categoriesById.getOrDefault(item.categoryId(), "") : "";
                    boolean isExcludedFromReporting =
                            "account_deletion_transfer".equalsIgnoreCase(item.originKind());

                    // Column 0: Date
                    row.createCell(0).setCellValue(item.txnDate() != null ? item.txnDate().toString() : "");
                    // Column 1: Type
                    row.createCell(1)
                            .setCellValue(item.type() != null ? item.type().name().toLowerCase() : "");
                    // Column 2: Amount (numeric for Excel calculations)
                    Cell amountCell = row.createCell(2);
                    if (item.amount() != null) {
                        amountCell.setCellValue(item.amount().doubleValue());
                    } else {
                        amountCell.setCellValue(0.0);
                    }
                    amountCell.setCellStyle(numberStyle);
                    // Column 3: Currency
                    row.createCell(3).setCellValue(item.currency() != null ? item.currency().name() : "");
                    // Column 4: Account
                    row.createCell(4).setCellValue(accountName);
                    // Column 5: Transfer To
                    row.createCell(5).setCellValue(toAccountName);
                    // Column 6: Category
                    row.createCell(6).setCellValue(categoryName);
                    // Column 7: Counterparty
                    row.createCell(7)
                            .setCellValue(item.counterpartyName() != null ? item.counterpartyName() : "");
                    // Column 8: Note
                    row.createCell(8).setCellValue(item.note() != null ? item.note() : "");
                    // Column 9: Status
                    row.createCell(9)
                            .setCellValue(item.postingStatus() != null ? item.postingStatus() : "posted");
                    // Column 10: Origin Kind
                    row.createCell(10).setCellValue(item.originKind() != null ? item.originKind() : "");
                    // Column 11: Origin Account
                    row.createCell(11)
                            .setCellValue(item.originAccountName() != null ? item.originAccountName() : "");
                    // Column 12: Origin Direction
                    row.createCell(12)
                            .setCellValue(
                                    item.originTransferDirection() != null ? item.originTransferDirection() : "");
                    // Column 13: Excluded From Reports
                    row.createCell(13).setCellValue(isExcludedFromReporting ? "true" : "false");

                    totalWritten++;
                }

                currentPage++;
                if (totalWritten >= page.total() || page.items().size() < BATCH_SIZE) {
                    break;
                }
            }

            // Step 4: Set standard column widths for clean readability
            sheet.setColumnWidth(0, 14 * 256); // Date
            sheet.setColumnWidth(1, 12 * 256); // Type
            sheet.setColumnWidth(2, 16 * 256); // Amount
            sheet.setColumnWidth(3, 10 * 256); // Currency
            sheet.setColumnWidth(4, 20 * 256); // Account
            sheet.setColumnWidth(5, 20 * 256); // Transfer To
            sheet.setColumnWidth(6, 20 * 256); // Category
            sheet.setColumnWidth(7, 24 * 256); // Counterparty
            sheet.setColumnWidth(8, 30 * 256); // Note
            sheet.setColumnWidth(9, 12 * 256); // Status
            sheet.setColumnWidth(10, 24 * 256); // Origin Kind
            sheet.setColumnWidth(11, 20 * 256); // Origin Account
            sheet.setColumnWidth(12, 16 * 256); // Origin Direction
            sheet.setColumnWidth(13, 22 * 256); // Excluded From Reports

            // Step 5: Create "Metadata" info sheet
            Sheet infoSheet = workbook.createSheet("Metadata");
            int infoRowIdx = 0;
            createMetadataRow(
                    infoSheet,
                    infoRowIdx++,
                    "Exported At",
                    OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            createMetadataRow(
                    infoSheet,
                    infoRowIdx++,
                    "From Date",
                    query.from() != null ? query.from().toString() : "All");
            createMetadataRow(
                    infoSheet, infoRowIdx++, "To Date", query.to() != null ? query.to().toString() : "All");
            createMetadataRow(infoSheet, infoRowIdx++, "Total Rows", String.valueOf(totalWritten));
            createMetadataRow(infoSheet, infoRowIdx++, "Application", "Kakeibo 家計簿");
            infoSheet.setColumnWidth(0, 18 * 256);
            infoSheet.setColumnWidth(1, 35 * 256);

            // Step 6: Write workbook to output stream
            workbook.write(outputStream);
            outputStream.flush();

            // Dispose temporary files used for streaming
            workbook.dispose();

            return totalWritten;
        }
    }

    private void createMetadataRow(Sheet sheet, int rowIdx, String label, String value) {
        Row row = sheet.createRow(rowIdx);
        row.createCell(0).setCellValue(label);
        row.createCell(1).setCellValue(value);
    }
}
