package kakeibo.contexts.dataportability.csv.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ColumnAutoDetectorTest {

    @Test
    @DisplayName("Should detect UTF-8, comma delimiter, and Japanese headers")
    void shouldDetectJapaneseHeaders() {
        String csv = "日付,利用金額,費目,口座,メモ\n2026-08-01,1500,食費,現金,コンビニ\n";
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);

        ColumnAutoDetector detector = new ColumnAutoDetector();
        ColumnAutoDetector.DetectionResult result = detector.detect(bytes);

        assertThat(result.encoding()).isEqualTo("UTF-8");
        assertThat(result.delimiter()).isEqualTo(',');
        assertThat(result.headers()).containsExactly("日付", "利用金額", "費目", "口座", "メモ");

        CsvColumnMapping mapping = result.suggestedMapping();
        assertThat(mapping.txnDateColumn()).isEqualTo("日付");
        assertThat(mapping.amountColumn()).isEqualTo("利用金額");
        assertThat(mapping.categoryColumn()).isEqualTo("費目");
        assertThat(mapping.accountColumn()).isEqualTo("口座");
        assertThat(mapping.noteColumn()).isEqualTo("メモ");
        assertThat(mapping.isValid()).isTrue();

        assertThat(result.previewRows()).hasSize(1);
        assertThat(result.previewRows().get(0))
                .containsExactly("2026-08-01", "1500", "食費", "現金", "コンビニ");
    }

    @Test
    @DisplayName("Should detect tab delimiter and dual income/expense columns")
    void shouldDetectTabDelimiterAndDualAmounts() {
        String tsv = "Date\tIncome\tExpense\tCategory\tPayee\n2026/08/02\t\t5000\tDining\tRestaurant\n";
        byte[] bytes = tsv.getBytes(StandardCharsets.UTF_8);

        ColumnAutoDetector detector = new ColumnAutoDetector();
        ColumnAutoDetector.DetectionResult result = detector.detect(bytes);

        assertThat(result.delimiter()).isEqualTo('\t');
        CsvColumnMapping mapping = result.suggestedMapping();
        assertThat(mapping.txnDateColumn()).isEqualTo("Date");
        assertThat(mapping.incomeAmountColumn()).isEqualTo("Income");
        assertThat(mapping.expenseAmountColumn()).isEqualTo("Expense");
        assertThat(mapping.categoryColumn()).isEqualTo("Category");
        assertThat(mapping.counterpartyColumn()).isEqualTo("Payee");
        assertThat(mapping.isValid()).isTrue();
    }
}
