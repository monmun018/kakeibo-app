package kakeibo.contexts.dataportability.csv.infrastructure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class CsvTransactionWriterTest {

    @Test
    @DisplayName("Should write CSV with UTF-8 BOM, headers, and resolved names")
    void shouldWriteCsvWithHeadersAndResolvedNames() throws Exception {
        TransactionQueryService queryService = mock(TransactionQueryService.class);

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();

        TransactionReadItem item1 =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(1500),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 1),
                        accountId,
                        null,
                        categoryId,
                        "7-Eleven",
                        "Lunch, bento",
                        "posted");

        when(queryService.list(any()))
                .thenReturn(new PageResult<>(List.of(item1), 0, 500, 1))
                .thenReturn(new PageResult<>(List.of(), 1, 500, 1));

        Map<UUID, String> accounts = Map.of(accountId, "Wallet (Cash)");
        Map<UUID, String> categories = Map.of(categoryId, "Food & Dining");

        CsvTransactionWriter writer = new CsvTransactionWriter();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        ListTransactionsQuery query =
                new ListTransactionsQuery(userId, null, null, null, null, null, null, 0, 500);
        int written = writer.write(query, accounts, categories, queryService, outputStream);

        assertThat(written).isEqualTo(1);

        byte[] bytes = outputStream.toByteArray();
        byte[] utf8Bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        assertThat(bytes).startsWith(utf8Bom);

        String content = new String(bytes, StandardCharsets.UTF_8);
        assertThat(content)
                .contains(
                        "txn_date,type,amount,currency,account_name,to_account_name,category_name,counterparty,note,posting_status,origin_kind,origin_account_name,origin_transfer_direction,excluded_from_reporting");
        assertThat(content)
                .contains(
                        "2026-08-01,expense,1500,JPY,Wallet (Cash),,Food & Dining,7-Eleven,\"Lunch, bento\",posted,,,,false");
    }

    @Test
    @DisplayName(
            "Should write converted deletion transfer with origin metadata and excluded from reporting true")
    void shouldWriteConvertedTransferWithOriginMetadata() throws Exception {
        TransactionQueryService queryService = mock(TransactionQueryService.class);

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID originAccountId = UUID.randomUUID();

        TransactionReadItem convertedItem =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.INCOME,
                        BigDecimal.valueOf(10000),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 15),
                        accountId,
                        null,
                        null,
                        null,
                        "Transfer preservation",
                        "posted",
                        null,
                        "account_deletion_transfer",
                        originAccountId,
                        "Deleted Bank",
                        "INCOMING",
                        UUID.randomUUID(),
                        OffsetDateTime.now());

        when(queryService.list(any()))
                .thenReturn(new PageResult<>(List.of(convertedItem), 0, 500, 1))
                .thenReturn(new PageResult<>(List.of(), 1, 500, 1));

        Map<UUID, String> accounts = Map.of(accountId, "Surviving Wallet");
        Map<UUID, String> categories = Map.of();

        CsvTransactionWriter writer = new CsvTransactionWriter();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        ListTransactionsQuery query =
                new ListTransactionsQuery(userId, null, null, null, null, null, null, 0, 500);
        int written = writer.write(query, accounts, categories, queryService, outputStream);

        assertThat(written).isEqualTo(1);

        String content = new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
        assertThat(content)
                .contains(
                        "2026-08-15,income,10000,JPY,Surviving Wallet,,,,Transfer preservation,posted,account_deletion_transfer,Deleted Bank,INCOMING,true");
    }

    @Test
    @DisplayName("Should neutralize formula triggers in user-supplied text fields")
    void shouldNeutralizeFormulaTriggersInTextFields() throws Exception {
        TransactionQueryService queryService = mock(TransactionQueryService.class);

        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();

        TransactionReadItem item =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(1000),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 1),
                        accountId,
                        null,
                        categoryId,
                        "=cmd|' /C calc'!A0",
                        "@dangerous_formula",
                        "posted");

        when(queryService.list(any()))
                .thenReturn(new PageResult<>(List.of(item), 0, 500, 1))
                .thenReturn(new PageResult<>(List.of(), 1, 500, 1));

        Map<UUID, String> accounts = Map.of(accountId, "+SpecialAccount");
        Map<UUID, String> categories = Map.of(categoryId, "-DiscountCat");

        CsvTransactionWriter writer = new CsvTransactionWriter();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        ListTransactionsQuery query =
                new ListTransactionsQuery(userId, null, null, null, null, null, null, 0, 500);
        writer.write(query, accounts, categories, queryService, outputStream);

        String content = new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
        // Formulas neutralized with single-quote prefix
        assertThat(content).contains("'+SpecialAccount");
        assertThat(content).contains("'-DiscountCat");
        assertThat(content).contains("'=cmd|' /C calc'!A0");
        assertThat(content).contains("'@dangerous_formula");
    }

    @Test
    @DisplayName("Should preserve search query across paginated batches")
    void shouldPreserveSearchQueryAcrossPaginatedBatches() throws Exception {
        TransactionQueryService queryService = mock(TransactionQueryService.class);
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();

        TransactionReadItem item1 =
                new TransactionReadItem(
                        UUID.randomUUID(),
                        TransactionType.EXPENSE,
                        BigDecimal.valueOf(1500),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 1),
                        accountId,
                        null,
                        categoryId,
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

        CsvTransactionWriter writer = new CsvTransactionWriter();
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        ListTransactionsQuery initialQuery =
                new ListTransactionsQuery(userId, null, null, null, null, null, "coffee", 0, 500);

        int written = writer.write(initialQuery, Map.of(), Map.of(), queryService, outputStream);

        assertThat(written).isEqualTo(500);
        Mockito.verify(queryService).list(expectedPage0);
        Mockito.verify(queryService).list(expectedPage1);
    }
}
