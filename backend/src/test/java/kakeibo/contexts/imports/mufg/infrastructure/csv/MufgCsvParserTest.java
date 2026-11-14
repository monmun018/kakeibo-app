package kakeibo.contexts.imports.mufg.infrastructure.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.Charset;
import java.time.LocalDate;
import kakeibo.contexts.imports.mufg.domain.MufgCsvParseResult;
import kakeibo.contexts.imports.mufg.domain.MufgCsvRow;
import org.junit.jupiter.api.Test;

class MufgCsvParserTest {

    private static final Charset CP932 = Charset.forName("Windows-31J");
    private final MufgCsvParser parser = new MufgCsvParser();

    private static final String HEADER = "日付,摘要,摘要内容,支払い金額,預かり金額,差引残高,メモ,未資金化区分,入払区分\r\n";

    @Test
    void parsesValidCp932CsvWithPaymentAndDeposit() {
        String csv =
                HEADER
                        + "2026/7/2,デビット１,５９０５５９　スイカ　ケイタイ,\"1,000\",,\"99,418\",,,振替支払い\r\n"
                        + "2026/7/25,給与,カブシキガイシヤ ＡＢＣ,,\"250,000\",\"349,418\",,,振替入金\r\n";

        byte[] bytes = csv.getBytes(CP932);
        MufgCsvParseResult result = parser.parse(bytes);

        assertThat(result.rows()).hasSize(2);
        assertThat(result.warnings()).isEmpty();

        MufgCsvRow row1 = result.rows().get(0);
        assertThat(row1.rowNumber()).isEqualTo(1);
        assertThat(row1.txnDate()).isEqualTo(LocalDate.of(2026, 7, 2));
        assertThat(row1.summary()).isEqualTo("デビット１");
        assertThat(row1.details()).isEqualTo("５９０５５９　スイカ　ケイタイ");
        assertThat(row1.paymentAmount()).isEqualByComparingTo("1000");
        assertThat(row1.depositAmount()).isNull();
        assertThat(row1.amount()).isEqualByComparingTo("1000");
        assertThat(row1.baseDirection()).isEqualTo("expense");
        assertThat(row1.runningBalance()).isEqualByComparingTo("99418");
        assertThat(row1.direction()).isEqualTo("振替支払い");
        assertThat(row1.counterpartyName()).isEqualTo("590559 スイカ ケイタイ");

        MufgCsvRow row2 = result.rows().get(1);
        assertThat(row2.rowNumber()).isEqualTo(2);
        assertThat(row2.txnDate()).isEqualTo(LocalDate.of(2026, 7, 25));
        assertThat(row2.paymentAmount()).isNull();
        assertThat(row2.depositAmount()).isEqualByComparingTo("250000");
        assertThat(row2.amount()).isEqualByComparingTo("250000");
        assertThat(row2.baseDirection()).isEqualTo("income");
        assertThat(row2.runningBalance()).isEqualByComparingTo("349418");
        assertThat(row2.direction()).isEqualTo("振替入金");
        assertThat(row2.counterpartyName()).isEqualTo("カブシキガイシヤ ABC");
    }

    @Test
    void handlesUtf8BomGracefully() {
        byte[] utf8Bom = new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] content = (HEADER + "2026/7/2,デビット１,,1000,,99418,,,支払い\r\n").getBytes(CP932);
        byte[] allBytes = new byte[utf8Bom.length + content.length];
        System.arraycopy(utf8Bom, 0, allBytes, 0, utf8Bom.length);
        System.arraycopy(content, 0, allBytes, utf8Bom.length, content.length);

        MufgCsvParseResult result = parser.parse(allBytes);
        assertThat(result.rows()).hasSize(1);
        assertThat(result.rows().get(0).counterpartyName()).isEqualTo("デビット1");
    }

    @Test
    void rejectsHeaderMismatch() {
        String invalidHeaderCsv =
                "Date,Summary,Details,Payment,Deposit,Balance,Memo,Funds,Direction\r\n";
        byte[] bytes = invalidHeaderCsv.getBytes(CP932);

        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOf(MufgCsvParseException.class)
                .hasMessageContaining("MUFG_CSV_HEADER_MISMATCH");
    }

    @Test
    void rejectsBothPaymentAndDepositPopulated() {
        String csv = HEADER + "2026/7/2,デビット１,詳細,1000,2000,99418,,,支払い\r\n";
        byte[] bytes = csv.getBytes(CP932);

        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOf(MufgCsvParseException.class)
                .hasMessageContaining("MUFG_CSV_INVALID_ROW");
    }

    @Test
    void rejectsNeitherPaymentNorDepositPopulated() {
        String csv = HEADER + "2026/7/2,デビット１,詳細,,,99418,,,支払い\r\n";
        byte[] bytes = csv.getBytes(CP932);

        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOf(MufgCsvParseException.class)
                .hasMessageContaining("MUFG_CSV_INVALID_ROW");
    }

    @Test
    void rejectsDirectionMismatch() {
        // payment amount with 入金 direction
        String csv = HEADER + "2026/7/2,デビット１,詳細,1000,,99418,,,入金\r\n";
        byte[] bytes = csv.getBytes(CP932);

        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOf(MufgCsvParseException.class)
                .hasMessageContaining("MUFG_CSV_INVALID_ROW");
    }

    @Test
    void recordsWarningOnBalanceMismatch() {
        // previous balance 100000, payment 1000, expected 99000 but csv has 95000
        String csv =
                HEADER + "2026/7/1,デビット１,,1000,,100000,,,支払い\r\n" + "2026/7/2,デビット２,,1000,,95000,,,支払い\r\n";
        byte[] bytes = csv.getBytes(CP932);

        MufgCsvParseResult result = parser.parse(bytes);
        assertThat(result.rows()).hasSize(2);
        assertThat(result.warnings()).anyMatch(w -> w.contains("MUFG_BALANCE_MISMATCH"));
    }

    @Test
    void recordsWarningOnNonEmptyFundsStatus() {
        String csv = HEADER + "2026/7/1,手形,,1000,,100000,,1,支払い\r\n";
        byte[] bytes = csv.getBytes(CP932);

        MufgCsvParseResult result = parser.parse(bytes);
        assertThat(result.rows()).hasSize(1);
        assertThat(result.warnings()).anyMatch(w -> w.contains("funds status"));
    }

    @Test
    void preservesMemoInRowForPreview() {
        String csv = HEADER + "2026/7/1,デビット１,,1000,,100000,ユーザーメモ,,支払い\r\n";
        byte[] bytes = csv.getBytes(CP932);

        MufgCsvParseResult result = parser.parse(bytes);
        assertThat(result.rows()).hasSize(1);
        assertThat(result.rows().get(0).memo()).isEqualTo("ユーザーメモ");
    }
}
