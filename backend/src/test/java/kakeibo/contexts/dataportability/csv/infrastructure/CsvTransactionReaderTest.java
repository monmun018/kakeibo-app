package kakeibo.contexts.dataportability.csv.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import kakeibo.contexts.dataportability.csv.infrastructure.CsvTransactionReader.ParsedRow;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CsvTransactionReaderTest {

    @Test
    @DisplayName("Should parse standard and Japanese Wareki dates and formatted amounts")
    void shouldParseStandardAndWarekiDates() {
        String csv =
                "Date,Amount,Type,Account,Category,Note\n"
                        + "2026-08-01,1500,expense,Wallet,Food,Lunch\n"
                        + "令和8年8月2日,\"¥2,000\",income,Bank,Salary,Bonus\n"
                        + "2026/08/03,(500),expense,Wallet,Transport,Train\n"
                        + "invalid-date,1000,expense,Wallet,Food,Bad date\n";

        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        ColumnAutoDetector detector = new ColumnAutoDetector();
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

        CsvTransactionReader reader = new CsvTransactionReader();
        List<ParsedRow> rows = reader.parse(bytes, StandardCharsets.UTF_8, ',', mapping, detector);

        assertThat(rows).hasSize(4);

        // Row 1
        ParsedRow row1 = rows.get(0);
        assertThat(row1.isValid()).isTrue();
        assertThat(row1.txnDate()).isEqualTo(LocalDate.of(2026, 8, 1));
        assertThat(row1.amount()).isEqualByComparingTo(BigDecimal.valueOf(1500));
        assertThat(row1.type()).isEqualTo(TransactionType.EXPENSE);

        // Row 2 (Wareki Reiwa 8 = 2026)
        ParsedRow row2 = rows.get(1);
        assertThat(row2.isValid()).isTrue();
        assertThat(row2.txnDate()).isEqualTo(LocalDate.of(2026, 8, 2));
        assertThat(row2.amount()).isEqualByComparingTo(BigDecimal.valueOf(2000));
        assertThat(row2.type()).isEqualTo(TransactionType.INCOME);

        // Row 3 (Parenthesized negative amount)
        ParsedRow row3 = rows.get(2);
        assertThat(row3.isValid()).isTrue();
        assertThat(row3.txnDate()).isEqualTo(LocalDate.of(2026, 8, 3));
        assertThat(row3.amount()).isEqualByComparingTo(BigDecimal.valueOf(500));
        assertThat(row3.type()).isEqualTo(TransactionType.EXPENSE);

        // Row 4 (Invalid date)
        ParsedRow row4 = rows.get(3);
        assertThat(row4.isValid()).isFalse();
        assertThat(row4.errorReason()).contains("invalid_date");
    }
}
