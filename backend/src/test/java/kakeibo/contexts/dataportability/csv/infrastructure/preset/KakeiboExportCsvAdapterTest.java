package kakeibo.contexts.dataportability.csv.infrastructure.preset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.domain.CsvDocument;
import kakeibo.contexts.dataportability.csv.domain.CsvHeaderMatch;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow.Outcome;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvDocumentReader;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionWriter;
import kakeibo.contexts.ledger.transaction.application.ListTransactionsQuery;
import kakeibo.contexts.ledger.transaction.application.PageResult;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryService;
import kakeibo.contexts.ledger.transaction.application.TransactionReadItem;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class KakeiboExportCsvAdapterTest {

    private final CsvTransactionWriter writer = new CsvTransactionWriter();
    private final CsvDocumentReader reader = new CsvDocumentReader();
    private final KakeiboExportCsvAdapter adapter = new KakeiboExportCsvAdapter();

    @Test
    @DisplayName("Round-trips CsvTransactionWriter output and isolates pending/system rows")
    void parsesRealCsvTransactionWriterOutput() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID cashId = UUID.randomUUID();
        UUID bankId = UUID.randomUUID();
        UUID foodCatId = UUID.randomUUID();
        UUID salaryCatId = UUID.randomUUID();

        TransactionReadItem expense =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(1200),
                        Currency.JPY,
                        LocalDate.of(2026, 10, 1),
                        cashId,
                        null,
                        foodCatId,
                        "Cafe Example",
                        "=SUM(1,1)",
                        "posted",
                        null,
                        "regular",
                        null,
                        null,
                        null,
                        null,
                        null);
        TransactionReadItem income =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.INCOME,
                        BigDecimal.valueOf(250000),
                        Currency.JPY,
                        LocalDate.of(2026, 10, 2),
                        bankId,
                        null,
                        salaryCatId,
                        "Employer",
                        "Monthly salary",
                        "posted",
                        null,
                        "regular",
                        null,
                        null,
                        null,
                        null,
                        null);
        TransactionReadItem transfer =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.TRANSFER,
                        BigDecimal.valueOf(10000),
                        Currency.JPY,
                        LocalDate.of(2026, 10, 3),
                        bankId,
                        cashId,
                        null,
                        null,
                        "ATM withdrawal",
                        "posted",
                        null,
                        "regular",
                        null,
                        null,
                        null,
                        null,
                        null);
        TransactionReadItem pendingRow =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(500),
                        Currency.JPY,
                        LocalDate.of(2026, 10, 4),
                        cashId,
                        null,
                        foodCatId,
                        "Mart",
                        "Pending",
                        "pending",
                        null,
                        "regular",
                        null,
                        null,
                        null,
                        null,
                        null);
        TransactionReadItem deletionTransfer =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.TRANSFER,
                        BigDecimal.valueOf(3000),
                        Currency.JPY,
                        LocalDate.of(2026, 10, 5),
                        cashId,
                        bankId,
                        null,
                        null,
                        "Cleanup",
                        "posted",
                        null,
                        "account_deletion_transfer",
                        cashId,
                        "Old Wallet",
                        "outgoing",
                        null,
                        null);

        TransactionQueryService queries = mock(TransactionQueryService.class);
        when(queries.list(any()))
                .thenReturn(
                        new PageResult<>(
                                List.of(expense, income, transfer, pendingRow, deletionTransfer), 0, 500, 5));

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        writer.write(
                new ListTransactionsQuery(userId, null, null, null, null, null, null, 0, 500),
                Map.of(cashId, "Wallet", bankId, "Main Bank"),
                Map.of(foodCatId, "Food", salaryCatId, "Salary"),
                queries,
                baos);

        CsvDocument doc = reader.read(baos.toByteArray());
        assertThat(adapter.match(doc.headers()).status()).isEqualTo(CsvHeaderMatch.Status.MATCHED);

        List<CsvParsedRow> parsed =
                doc.rows().stream().map(r -> adapter.parse(r, doc.headers(), Map.of())).toList();

        assertThat(parsed).hasSize(5);
        assertThat(parsed.get(0).outcome()).isEqualTo(Outcome.CANDIDATE);
        assertThat(parsed.get(0).counterparty()).isEqualTo("Cafe Example");
        assertThat(parsed.get(0).note()).isEqualTo("'=SUM(1,1)");
        assertThat(parsed.get(0).dedupeKey()).isNull();

        assertThat(parsed.get(1).outcome()).isEqualTo(Outcome.CANDIDATE);
        assertThat(parsed.get(1).type()).isEqualTo(TransactionType.INCOME);

        assertThat(parsed.get(2).outcome()).isEqualTo(Outcome.CANDIDATE);
        assertThat(parsed.get(2).type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(parsed.get(2).toAccountRef()).isEqualTo("Wallet");

        assertThat(parsed.get(3).outcome()).isEqualTo(Outcome.INVALID);
        assertThat(parsed.get(3).reasonCode()).isEqualTo("unsupported_posting_status");

        assertThat(parsed.get(4).outcome()).isEqualTo(Outcome.INVALID);
        assertThat(parsed.get(4).reasonCode()).isEqualTo("system_origin_excluded");
    }

    @Test
    @DisplayName("inspectReferences separates same category name by income and expense type")
    void inspectReferencesSeparatesSameCategoryNameByType() throws Exception {
        String csv =
                "txn_date,type,amount,currency,account_name,to_account_name,category_name,counterparty,note,posting_status,origin_kind,origin_account_name,origin_transfer_direction,excluded_from_reporting\n"
                        + "2026-10-01,income,1000,JPY,Wallet,,Other,Payer,Bonus,posted,regular,,,false\n"
                        + "2026-10-02,expense,500,JPY,Wallet,,Other,Shop,Snack,posted,regular,,,false\n";
        CsvDocument doc = reader.read(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        KakeiboExportCsvAdapter.KakeiboExportInspection inspection =
                adapter.inspectReferences(doc.rows(), doc.headers());

        assertThat(inspection.categoryRefs())
                .containsExactly(
                        new KakeiboExportCsvAdapter.KakeiboExportCategoryRef(
                                "income:Other", "Other", "income"),
                        new KakeiboExportCsvAdapter.KakeiboExportCategoryRef(
                                "expense:Other", "Other", "expense"));
    }
}
