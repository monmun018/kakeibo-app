package kakeibo.contexts.dataportability.csv.infrastructure;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.ListTransactionsQuery;
import kakeibo.contexts.ledger.transaction.application.PageResult;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.application.TransactionReadItem;
import org.springframework.stereotype.Component;

/** Writes transaction datasets into RFC-4180 compliant CSV format with UTF-8 BOM. */
@Component
public class CsvTransactionWriter {

    private static final int BATCH_SIZE = 500;
    private static final String CSV_HEADER =
            "txn_date,type,amount,currency,account_name,to_account_name,category_name,counterparty,note,posting_status,origin_kind,origin_account_name,origin_transfer_direction,excluded_from_reporting\n";

    /**
     * Streams transactions matching the query into the given output stream in CSV format.
     *
     * @param query the transaction list query criteria
     * @param accountsById map of account IDs to account display names
     * @param categoriesById map of category IDs to category display names
     * @param transactionQueries the query service to fetch transaction batches
     * @param outputStream the stream to write CSV bytes into
     * @return the total number of transaction rows written
     * @throws IOException if writing to the output stream fails
     */
    public int write(
            ListTransactionsQuery query,
            Map<UUID, String> accountsById,
            Map<UUID, String> categoriesById,
            TransactionQueryService transactionQueries,
            OutputStream outputStream)
            throws IOException {

        BufferedWriter writer =
                new BufferedWriter(new OutputStreamWriter(outputStream, StandardCharsets.UTF_8));

        // Step 1: Write UTF-8 BOM so spreadsheet applications (e.g. Excel) detect UTF-8 correctly
        writer.write('\uFEFF');

        // Step 2: Write standard CSV header line
        writer.write(CSV_HEADER);

        // Step 3: Stream transaction pages incrementally to keep memory usage low
        int currentPage = 0;
        int totalWritten = 0;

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
                String accountName =
                        item.accountId() != null ? accountsById.getOrDefault(item.accountId(), "") : "";
                String toAccountName =
                        item.toAccountId() != null ? accountsById.getOrDefault(item.toAccountId(), "") : "";
                String categoryName =
                        item.categoryId() != null ? categoriesById.getOrDefault(item.categoryId(), "") : "";
                boolean isExcludedFromReporting =
                        "account_deletion_transfer".equalsIgnoreCase(item.originKind());

                String line =
                        String.join(
                                ",",
                                escapeCsv(item.txnDate() != null ? item.txnDate().toString() : ""),
                                escapeCsv(item.type() != null ? item.type().name().toLowerCase() : ""),
                                escapeCsv(item.amount() != null ? item.amount().toPlainString() : "0"),
                                escapeCsv(item.currency() != null ? item.currency().name() : ""),
                                escapeCsvText(accountName),
                                escapeCsvText(toAccountName),
                                escapeCsvText(categoryName),
                                escapeCsvText(item.counterpartyName() != null ? item.counterpartyName() : ""),
                                escapeCsvText(item.note() != null ? item.note() : ""),
                                escapeCsv(item.postingStatus() != null ? item.postingStatus() : "posted"),
                                escapeCsv(item.originKind() != null ? item.originKind() : ""),
                                escapeCsvText(item.originAccountName() != null ? item.originAccountName() : ""),
                                escapeCsv(
                                        item.originTransferDirection() != null ? item.originTransferDirection() : ""),
                                escapeCsv(isExcludedFromReporting ? "true" : "false"));

                writer.write(line);
                writer.write('\n');
                totalWritten++;
            }

            currentPage++;
            if (totalWritten >= page.total() || page.items().size() < BATCH_SIZE) {
                break;
            }
        }

        writer.flush();
        return totalWritten;
    }

    /** Neutralizes formula execution triggers in spreadsheet applications for text values. */
    private String escapeCsvText(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = value;
        if (sanitized.startsWith("=")
                || sanitized.startsWith("+")
                || sanitized.startsWith("-")
                || sanitized.startsWith("@")
                || sanitized.startsWith("\t")
                || sanitized.startsWith("\r")) {
            sanitized = "'" + sanitized;
        }
        return escapeCsv(sanitized);
    }

    /** Escapes a single CSV cell value according to RFC 4180 rules. */
    private String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",")
                || value.contains("\"")
                || value.contains("\n")
                || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
