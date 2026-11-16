package kakeibo.contexts.dataportability.csv.infrastructure;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import kakeibo.contexts.dataportability.csv.application.CsvPresetException;
import kakeibo.contexts.dataportability.csv.domain.CsvDocument;
import kakeibo.contexts.dataportability.csv.domain.CsvRawRow;
import org.springframework.stereotype.Component;

/**
 * Structural RFC-4180 CSV parser supporting UTF-8 (with optional BOM), CRLF/LF line endings, quoted
 * fields, escaped quotes, and multi-line fields without inferring column semantics.
 */
@Component
public class CsvDocumentReader {

    public static final int MAX_FILE_BYTES = 10 * 1024 * 1024;
    public static final int MAX_DATA_ROWS = 50_000;

    /** Reads raw CSV bytes into a header list and ordered logical data rows using UTF-8 and comma. */
    public CsvDocument read(byte[] bytes) {
        return read(bytes, StandardCharsets.UTF_8, ',');
    }

    /** Reads raw CSV bytes into a {@link CsvDocument} with the declared charset and delimiter. */
    public CsvDocument read(byte[] bytes, Charset charset, char delimiter) {
        if (bytes == null || bytes.length == 0) {
            throw CsvPresetException.malformedFile("Uploaded CSV file is empty.");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw CsvPresetException.malformedFile(
                    "Uploaded CSV file exceeds the maximum allowed size of 10 MB.");
        }

        String text = decodeStrict(bytes, charset);
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }

        List<CsvRawRow> allRecords = parseRecords(text, delimiter);
        if (allRecords.isEmpty()) {
            throw CsvPresetException.malformedFile("Uploaded CSV file does not contain a header row.");
        }

        List<String> headers = allRecords.getFirst().cells();
        if (headers.isEmpty()) {
            throw CsvPresetException.malformedFile("Uploaded CSV header row is empty.");
        }

        List<CsvRawRow> dataRows =
                allRecords.size() > 1 ? allRecords.subList(1, allRecords.size()) : List.of();
        if (dataRows.size() > MAX_DATA_ROWS) {
            throw CsvPresetException.malformedFile(
                    "Uploaded CSV exceeds maximum allowed row count (" + MAX_DATA_ROWS + ").");
        }

        return new CsvDocument(headers, dataRows);
    }

    private String decodeStrict(byte[] bytes, Charset charset) {
        try {
            CharsetDecoder decoder =
                    charset.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT);
            return decoder.decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException ex) {
            throw CsvPresetException.malformedFile(
                    "File encoding could not be decoded as " + charset.name() + ".");
        }
    }

    private List<CsvRawRow> parseRecords(String text, char delimiter) {
        List<CsvRawRow> records = new ArrayList<>();
        int length = text.length();
        int index = 0;
        int lineNumber = 1;

        while (index < length) {
            // Skip completely blank lines outside quotes
            int blankAdvance = trySkipBlankLine(text, index);
            if (blankAdvance >= 0) {
                index = blankAdvance;
                lineNumber++;
                continue;
            }
            if (isWhitespaceOnlyToEof(text, index)) {
                break;
            }

            int recordStartLine = lineNumber;
            int recordStartOffset = index;
            List<String> cells = new ArrayList<>();
            StringBuilder cell = new StringBuilder();
            boolean inQuotes = false;
            boolean recordComplete = false;

            while (index < length && !recordComplete) {
                char c = text.charAt(index);
                if (inQuotes) {
                    if (c == '"') {
                        if (index + 1 < length && text.charAt(index + 1) == '"') {
                            cell.append('"');
                            index += 2;
                        } else {
                            inQuotes = false;
                            index++;
                        }
                    } else if (c == '\r') {
                        cell.append('\n');
                        index += (index + 1 < length && text.charAt(index + 1) == '\n') ? 2 : 1;
                        lineNumber++;
                    } else if (c == '\n') {
                        cell.append('\n');
                        index++;
                        lineNumber++;
                    } else {
                        cell.append(c);
                        index++;
                    }
                } else {
                    if (c == '"' && cell.toString().isBlank()) {
                        cell.setLength(0);
                        inQuotes = true;
                        index++;
                    } else if (c == delimiter) {
                        cells.add(cell.toString());
                        cell.setLength(0);
                        index++;
                    } else if (c == '\r' || c == '\n') {
                        int lineEndOffset = index;
                        index += (c == '\r' && index + 1 < length && text.charAt(index + 1) == '\n') ? 2 : 1;
                        lineNumber++;
                        cells.add(cell.toString());
                        String rawRecord = text.substring(recordStartOffset, lineEndOffset);
                        records.add(new CsvRawRow(recordStartLine, cells, rawRecord));
                        recordComplete = true;
                    } else {
                        cell.append(c);
                        index++;
                    }
                }
            }

            if (!recordComplete) {
                if (inQuotes) {
                    throw CsvPresetException.malformedFile(
                            "CSV contains an unclosed quoted field starting at line " + recordStartLine + ".");
                }
                cells.add(cell.toString());
                String rawRecord = text.substring(recordStartOffset, length);
                records.add(new CsvRawRow(recordStartLine, cells, rawRecord));
            }
        }

        return records;
    }

    private int trySkipBlankLine(String text, int start) {
        int i = start;
        int len = text.length();
        while (i < len) {
            char c = text.charAt(i);
            if (c == '\r') {
                return (i + 1 < len && text.charAt(i + 1) == '\n') ? i + 2 : i + 1;
            }
            if (c == '\n') {
                return i + 1;
            }
            if (c != ' ' && c != '\t') {
                return -1;
            }
            i++;
        }
        return -1;
    }

    private boolean isWhitespaceOnlyToEof(String text, int start) {
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t') {
                return false;
            }
        }
        return true;
    }
}
