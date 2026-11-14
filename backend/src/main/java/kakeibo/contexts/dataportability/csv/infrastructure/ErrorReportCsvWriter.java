package kakeibo.contexts.dataportability.csv.infrastructure;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionReader.ParsedRow;
import org.springframework.stereotype.Component;

/** Writes invalid and rejected CSV import candidate rows into a downloadable error report. */
@Component
public class ErrorReportCsvWriter {

    private static final String HEADER =
            "row_number,txn_date,amount,type,account_name,to_account_name,category_name,note,error_reason\n";

    /**
     * Writes all invalid rows to the provided output stream in CSV format with UTF-8 BOM.
     *
     * @return number of invalid rows written
     * @throws IOException if writing to {@code outputStream} fails
     */
    public int write(List<ParsedRow> invalidRows, OutputStream outputStream) throws IOException {
        BufferedWriter writer =
                new BufferedWriter(new OutputStreamWriter(outputStream, StandardCharsets.UTF_8));

        // Write UTF-8 BOM
        writer.write('\uFEFF');
        writer.write(HEADER);

        for (ParsedRow row : invalidRows) {
            String line =
                    String.join(
                            ",",
                            String.valueOf(row.rowIndex()),
                            escapeCsv(row.txnDate() != null ? row.txnDate().toString() : ""),
                            escapeCsv(row.amount() != null ? row.amount().toPlainString() : ""),
                            escapeCsv(row.type() != null ? row.type().name().toLowerCase() : ""),
                            escapeCsv(row.accountName() != null ? row.accountName() : ""),
                            escapeCsv(row.toAccountName() != null ? row.toAccountName() : ""),
                            escapeCsv(row.categoryName() != null ? row.categoryName() : ""),
                            escapeCsv(row.note() != null ? row.note() : ""),
                            escapeCsv(row.errorReason() != null ? row.errorReason() : "unspecified_error"));

            writer.write(line);
            writer.write('\n');
        }

        writer.flush();
        return invalidRows.size();
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        if (value.contains(",")
                || value.contains("\"")
                || value.contains("\n")
                || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
