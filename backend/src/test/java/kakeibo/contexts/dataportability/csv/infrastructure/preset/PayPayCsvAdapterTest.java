package kakeibo.contexts.dataportability.csv.infrastructure.preset;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import kakeibo.contexts.dataportability.csv.domain.CsvDocument;
import kakeibo.contexts.dataportability.csv.domain.CsvHeaderMatch;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow.Outcome;
import kakeibo.contexts.dataportability.csv.domain.CsvRawRow;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvDocumentReader;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class PayPayCsvAdapterTest {

    private final CsvDocumentReader reader = new CsvDocumentReader();
    private final PayPayCsvAdapter adapter = new PayPayCsvAdapter(new ObjectMapper());

    @Test
    @DisplayName("Parses synthetic JP and EN PayPay fixtures with all 10 tokens, combined methods, and stable cross-language dedupe keys")
    void parsesSyntheticJpAndEnFixtures() throws Exception {
        CsvDocument jpDoc = loadFixture("/fixtures/csv/paypay_synthetic_jp.csv");
        CsvDocument enDoc = loadFixture("/fixtures/csv/paypay_synthetic_en.csv");

        assertThat(adapter.match(jpDoc.headers()).status()).isEqualTo(CsvHeaderMatch.Status.MATCHED);
        assertThat(adapter.match(enDoc.headers()).status()).isEqualTo(CsvHeaderMatch.Status.MATCHED);

        Map<String, Object> defaultOpts = adapter.validateOptions(Map.of());
        Map<String, Object> withPointsOpts =
                adapter.validateOptions(Map.of("includePointTransactions", true));

        List<CsvParsedRow> jpDefault =
                jpDoc.rows().stream()
                        .map(r -> adapter.parse(r, jpDoc.headers(), defaultOpts))
                        .toList();
        List<CsvParsedRow> jpWithPoints =
                jpDoc.rows().stream()
                        .map(r -> adapter.parse(r, jpDoc.headers(), withPointsOpts))
                        .toList();
        List<CsvParsedRow> enDefault =
                enDoc.rows().stream()
                        .map(r -> adapter.parse(r, enDoc.headers(), defaultOpts))
                        .toList();
        List<CsvParsedRow> enWithPoints =
                enDoc.rows().stream()
                        .map(r -> adapter.parse(r, enDoc.headers(), withPointsOpts))
                        .toList();

        // No invalid rows in synthetic fixtures
        assertThat(jpWithPoints).noneMatch(r -> r.outcome() == Outcome.INVALID);
        assertThat(enWithPoints).noneMatch(r -> r.outcome() == Outcome.INVALID);

        // Default filtering excludes Top-Up and 4 point movement tokens
        assertThat(jpDefault.stream().filter(r -> r.outcome() == Outcome.FILTERED).count())
                .isEqualTo(5);
        assertThat(jpWithPoints.stream().filter(r -> r.outcome() == Outcome.FILTERED).count())
                .isEqualTo(1);
        assertThat(enDefault.stream().filter(r -> r.outcome() == Outcome.FILTERED).count())
                .isEqualTo(4);
        assertThat(enWithPoints.stream().filter(r -> r.outcome() == Outcome.FILTERED).count())
                .isEqualTo(1);

        // One Transaction ID shared across 4 rows (payment, points earned, refund, points removed) yields 4 unique keys
        Set<String> multiIdKeys =
                jpWithPoints.stream()
                        .filter(r -> "SYNTH_MULTI_1".equals(r.providerTransactionId()))
                        .map(CsvParsedRow::dedupeKey)
                        .collect(Collectors.toSet());
        assertThat(multiIdKeys).hasSize(4);

        // Combined multi-source method strips per-part amounts and marks explicitOnly(combined=true)
        CsvParsedRow jpCombined =
                jpDefault.stream()
                        .filter(r -> "SYNTH_0006".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow();
        assertThat(jpCombined.amount()).isEqualByComparingTo("1000");
        assertThat(jpCombined.accountCreationHint().autoCreatable()).isFalse();
        assertThat(jpCombined.accountCreationHint().combinedSource()).isTrue();
        assertThat(jpCombined.sourceAccountRef()).isEqualTo("COMBINED:PAYPAY_BALANCE+PAYPAY_POINT");

        // Shared transactions in JP and EN produce identical dedupeKey even when Method and Business Name differ
        String jpShared1 =
                jpDefault.stream()
                        .filter(r -> "SYNTH_SHARED_01".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow()
                        .dedupeKey();
        String enShared1 =
                enDefault.stream()
                        .filter(r -> "SYNTH_SHARED_01".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow()
                        .dedupeKey();
        assertThat(jpShared1).isEqualTo(enShared1);

        String jpShared2 =
                jpDefault.stream()
                        .filter(r -> "SYNTH_SHARED_02".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow()
                        .dedupeKey();
        String enShared2 =
                enDefault.stream()
                        .filter(r -> "SYNTH_SHARED_02".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow()
                        .dedupeKey();
        assertThat(jpShared2).isEqualTo(enShared2);

        // Bill payment -> EXPENSE; Expired points -> EXPENSE when includePointTransactions=true
        CsvParsedRow billRow =
                jpDefault.stream()
                        .filter(r -> "SYNTH_0004".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow();
        assertThat(billRow.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(billRow.txnDate()).isEqualTo(LocalDate.of(2026, 10, 4));

        CsvParsedRow expiredRow =
                jpWithPoints.stream()
                        .filter(r -> "SYNTH_0007".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow();
        assertThat(expiredRow.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(expiredRow.counterparty()).isNull();
        assertThat(expiredRow.accountCreationHint().accountType()).isEqualTo(AccountType.EWALLET);
        assertThat(expiredRow.accountCreationHint().accountProvider()).isEqualTo(AccountProvider.PAYPAY);

        // Invested -> EXPENSE when includePointTransactions=true
        CsvParsedRow investedRow =
                enWithPoints.stream()
                        .filter(r -> "SYNTH_EN_0001".equals(r.providerTransactionId()))
                        .findFirst()
                        .orElseThrow();
        assertThat(investedRow.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(investedRow.amount()).isEqualByComparingTo(BigDecimal.valueOf(350));
    }

    @Test
    @DisplayName("Detects missing/duplicate/mixed headers and rejects invalid PayPay row fields")
    void validatesHeadersAndInvalidRows() {
        List<String> missingOne =
                List.of(
                        "Date & Time",
                        "Amount Outgoing (Yen)",
                        "Amount Incoming (Yen)",
                        "Transaction Type",
                        "Business Name",
                        "Method");
        CsvHeaderMatch missingMatch = adapter.match(missingOne);
        assertThat(missingMatch.status()).isEqualTo(CsvHeaderMatch.Status.INVALID_HEADER);
        assertThat(missingMatch.missingColumns()).containsExactly("Transaction ID");

        List<String> mixed =
                List.of(
                        "取引日",
                        "Amount Outgoing (Yen)",
                        "Amount Incoming (Yen)",
                        "Transaction Type",
                        "Business Name",
                        "Method",
                        "Transaction ID");
        assertThat(adapter.match(mixed).diagnosticCode()).isEqualTo("PAYPAY_MIXED_LANGUAGE_HEADERS");

        List<String> headers =
                List.of(
                        "Date & Time",
                        "Amount Outgoing (Yen)",
                        "Amount Incoming (Yen)",
                        "Transaction Type",
                        "Business Name",
                        "Method",
                        "Transaction ID");
        Map<String, Object> opts = adapter.validateOptions(Map.of());

        CsvRawRow missingSecondsDateRow =
                new CsvRawRow(
                        2,
                        List.of(
                                "2026/10/01 09:15",
                                "100",
                                "-",
                                "Payment",
                                "Shop",
                                "PayPay Balance",
                                "ID1"),
                        "");
        assertThat(adapter.parse(missingSecondsDateRow, headers, opts).reasonCode())
                .isEqualTo("invalid_date");

        CsvRawRow unknownTypeRow =
                new CsvRawRow(
                        3,
                        List.of(
                                "2026/10/01 09:15:00",
                                "100",
                                "-",
                                "UnknownType",
                                "Shop",
                                "PayPay Balance",
                                "ID2"),
                        "");
        assertThat(adapter.parse(unknownTypeRow, headers, opts).reasonCode())
                .isEqualTo("unsupported_paypay_type");

        CsvRawRow bothAmountsPresentRow =
                new CsvRawRow(
                        4,
                        List.of(
                                "2026/10/01 09:15:00",
                                "100",
                                "200",
                                "Payment",
                                "Shop",
                                "PayPay Balance",
                                "ID3"),
                        "");
        assertThat(adapter.parse(bothAmountsPresentRow, headers, opts).reasonCode())
                .isEqualTo("invalid_amount");

        CsvRawRow wrongDirectionRow =
                new CsvRawRow(
                        5,
                        List.of(
                                "2026/10/01 09:15:00",
                                "-",
                                "200",
                                "Payment",
                                "Shop",
                                "PayPay Balance",
                                "ID4"),
                        "");
        assertThat(adapter.parse(wrongDirectionRow, headers, opts).reasonCode())
                .isEqualTo("amount_direction_mismatch");

        CsvRawRow missingTransactionIdRow =
                new CsvRawRow(
                        6,
                        List.of(
                                "2026/10/01 09:15:00",
                                "100",
                                "-",
                                "Payment",
                                "Shop",
                                "PayPay Balance",
                                "-"),
                        "");
        assertThat(adapter.parse(missingTransactionIdRow, headers, opts).reasonCode())
                .isEqualTo("missing_provider_transaction_id");
    }

    private CsvDocument loadFixture(String resourcePath) throws Exception {
        try (InputStream is = getClass().getResourceAsStream(resourcePath)) {
            assertThat(is).isNotNull();
            return reader.read(is.readAllBytes(), StandardCharsets.UTF_8, ',');
        }
    }
}
