package kakeibo.contexts.dataportability.csv.infrastructure;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import org.springframework.stereotype.Component;

/** Detects encoding, delimiters, and suggested column mappings from raw CSV bytes. */
@Component
public class ColumnAutoDetector {

    private static final Charset SHIFT_JIS = Charset.forName("Windows-31J");
    private static final Charset EUC_JP = Charset.forName("EUC-JP");
    private static final int MAX_SAMPLE_ROWS = 15;
    private static final int MAX_PREVIEW_ROWS = 10;

    /** Result structure carrying detected CSV file properties and parsed sample rows. */
    public record DetectionResult(
            String encoding,
            char delimiter,
            List<String> headers,
            CsvColumnMapping suggestedMapping,
            List<List<String>> previewRows,
            int estimatedTotalRows) {}

    /** Analyzes uploaded bytes to discover encoding, delimiter, headers, and mappings. */
    public DetectionResult detect(byte[] bytes) {
        // Step 1: Detect Character Encoding
        Charset charset = detectEncoding(bytes);

        // Step 2: Detect Delimiter
        char delimiter = detectDelimiter(bytes, charset);

        // Step 3: Parse Header and Sample Rows
        List<List<String>> sampleRows =
                parseSampleRows(bytes, charset, delimiter, MAX_SAMPLE_ROWS);

        List<String> headers = new ArrayList<>();
        List<List<String>> dataRows = new ArrayList<>();

        if (!sampleRows.isEmpty()) {
            headers = sampleRows.get(0);
            for (int i = 1; i < sampleRows.size(); i++) {
                dataRows.add(sampleRows.get(i));
            }
        }

        // Step 4: Auto-match column headers to Kakeibo fields
        CsvColumnMapping mapping = autoMapHeaders(headers);

        int estimatedRows = countEstimatedLines(bytes, charset);

        return new DetectionResult(
                charset.name(),
                delimiter,
                headers,
                mapping,
                dataRows.stream().limit(MAX_PREVIEW_ROWS).toList(),
                estimatedRows);
    }

    private Charset detectEncoding(byte[] bytes) {
        // Check UTF-8 BOM
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB
                && (bytes[2] & 0xFF) == 0xBF) {
            return StandardCharsets.UTF_8;
        }

        // Attempt UTF-8 validation
        try {
            java.nio.charset.CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder();
            decoder.decode(java.nio.ByteBuffer.wrap(bytes));
            return StandardCharsets.UTF_8;
        } catch (Exception ignored) {
            // Not strict UTF-8
        }

        // Try Shift-JIS / Windows-31J
        try {
            java.nio.charset.CharsetDecoder sjisDecoder = SHIFT_JIS.newDecoder();
            sjisDecoder.decode(java.nio.ByteBuffer.wrap(bytes));
            return SHIFT_JIS;
        } catch (Exception ignored) {
            // Fallback
        }

        return StandardCharsets.UTF_8;
    }

    private char detectDelimiter(byte[] bytes, Charset charset) {
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), charset))) {
            String firstLine = reader.readLine();
            if (firstLine == null) {
                return ',';
            }

            int commas = countChar(firstLine, ',');
            int tabs = countChar(firstLine, '\t');
            int semicolons = countChar(firstLine, ';');

            if (tabs > commas && tabs > semicolons) {
                return '\t';
            }
            if (semicolons > commas && semicolons > tabs) {
                return ';';
            }
            return ',';
        } catch (Exception ex) {
            return ',';
        }
    }

    private CsvColumnMapping autoMapHeaders(List<String> headers) {
        String dateCol = null;
        String amountCol = null;
        String incomeCol = null;
        String expenseCol = null;
        String typeCol = null;
        String acctCol = null;
        String toAcctCol = null;
        String catCol = null;
        String partyCol = null;
        String noteCol = null;

        for (String rawHeader : headers) {
            String h = rawHeader.trim().toLowerCase();

            if (dateCol == null
                    && (h.contains("date")
                            || h.contains("日付")
                            || h.contains("取引日")
                            || h.contains("利用日")
                            || h.contains("計上日"))) {
                dateCol = rawHeader;
            } else if (incomeCol == null
                    && (h.contains("入金") || h.contains("income") || h.contains("お預かり"))) {
                incomeCol = rawHeader;
            } else if (expenseCol == null
                    && (h.contains("出金")
                            || h.contains("expense")
                            || h.contains("お支払い")
                            || h.contains("お引出"))) {
                expenseCol = rawHeader;
            } else if (amountCol == null
                    && (h.contains("amount")
                            || h.contains("金額")
                            || h.contains("ご利用金額")
                            || h.contains("利用額")
                            || h.contains("支払金額"))) {
                amountCol = rawHeader;
            } else if (typeCol == null
                    && (h.contains("type") || h.contains("種類") || h.contains("区分") || h.contains("入出金"))) {
                typeCol = rawHeader;
            } else if (toAcctCol == null
                    && (h.contains("to_account") || h.contains("振替先") || h.contains("入金口座"))) {
                toAcctCol = rawHeader;
            } else if (acctCol == null
                    && (h.contains("account")
                            || h.contains("口座")
                            || h.contains("カード")
                            || h.contains("支払元"))) {
                acctCol = rawHeader;
            } else if (catCol == null
                    && (h.contains("category")
                            || h.contains("カテゴリ")
                            || h.contains("費目")
                            || h.contains("大項目"))) {
                catCol = rawHeader;
            } else if (partyCol == null
                    && (h.contains("payee")
                            || h.contains("相手先")
                            || h.contains("店名")
                            || h.contains("利用店舗")
                            || h.contains("取引先"))) {
                partyCol = rawHeader;
            } else if (noteCol == null
                    && (h.contains("note")
                            || h.contains("memo")
                            || h.contains("メモ")
                            || h.contains("摘要")
                            || h.contains("備考")
                            || h.contains("ご利用先")
                            || h.contains("内容"))) {
                noteCol = rawHeader;
            }
        }

        return new CsvColumnMapping(
                dateCol,
                amountCol,
                incomeCol,
                expenseCol,
                typeCol,
                acctCol,
                toAcctCol,
                catCol,
                partyCol,
                noteCol);
    }

    private List<List<String>> parseSampleRows(
            byte[] bytes, Charset charset, char delimiter, int maxRows) {
        List<List<String>> rows = new ArrayList<>();
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), charset))) {
            String line;
            while ((line = reader.readLine()) != null && rows.size() < maxRows) {
                if (line.isBlank()) {
                    continue;
                }
                // Remove UTF-8 BOM if present on first line
                if (rows.isEmpty() && line.startsWith("\uFEFF")) {
                    line = line.substring(1);
                }
                rows.add(parseLine(line, delimiter));
            }
        } catch (Exception ignored) {
        }
        return rows;
    }

    /** Parses a single CSV line honoring quotes and escaped delimiters. */
    public List<String> parseLine(String line, char delimiter) {
        List<String> tokens = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '\"') {
                    sb.append('\"');
                    i++; // skip escaped quote
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == delimiter && !inQuotes) {
                tokens.add(sb.toString().trim());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        tokens.add(sb.toString().trim());
        return tokens;
    }

    private int countEstimatedLines(byte[] bytes, Charset charset) {
        int count = 0;
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), charset))) {
            while (reader.readLine() != null) {
                count++;
            }
        } catch (Exception ignored) {
        }
        return Math.max(0, count - 1); // Exclude header row
    }

    private int countChar(String str, char ch) {
        int count = 0;
        for (char c : str.toCharArray()) {
            if (c == ch) count++;
        }
        return count;
    }
}
