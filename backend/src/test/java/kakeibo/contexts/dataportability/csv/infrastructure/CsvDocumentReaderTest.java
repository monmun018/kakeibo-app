package kakeibo.contexts.dataportability.csv.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import kakeibo.contexts.dataportability.csv.application.CsvPresetException;
import kakeibo.contexts.dataportability.csv.domain.CsvDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CsvDocumentReaderTest {

    private final CsvDocumentReader reader = new CsvDocumentReader();

    @Test
    @DisplayName("Reads UTF-8 BOM, CRLF/LF, quotes, escaped quotes, and multiline fields accurately")
    void readsBomCrlfLfQuotesAndMultilineFields() {
        String csv =
                "\uFEFFcol1,col2,col3\r\n"
                        + "\"hello, \"\"world\"\"\",\"line1\nline2\",plain\r\n"
                        + "\n"
                        + "a,b,\n";

        CsvDocument doc = reader.read(csv.getBytes(StandardCharsets.UTF_8));

        assertThat(doc.headers()).containsExactly("col1", "col2", "col3");
        assertThat(doc.rows()).hasSize(2);
        assertThat(doc.rows().get(0).rowNumber()).isEqualTo(2);
        assertThat(doc.rows().get(0).cells())
                .containsExactly("hello, \"world\"", "line1\nline2", "plain");
        assertThat(doc.rows().get(1).rowNumber()).isEqualTo(5);
        assertThat(doc.rows().get(1).cells()).containsExactly("a", "b", "");
    }

    @Test
    @DisplayName("Rejects empty file and unclosed quotes with CsvPresetException")
    void rejectsEmptyAndUnclosedQuotes() {
        assertThatThrownBy(() -> reader.read(new byte[0]))
                .isInstanceOf(CsvPresetException.class)
                .extracting("errorCode")
                .isEqualTo("CSV_MALFORMED_FILE");

        String unclosed = "a,b\n\"unclosed,val\n";
        assertThatThrownBy(() -> reader.read(unclosed.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(CsvPresetException.class)
                .extracting("errorCode")
                .isEqualTo("CSV_MALFORMED_FILE");
    }
}
