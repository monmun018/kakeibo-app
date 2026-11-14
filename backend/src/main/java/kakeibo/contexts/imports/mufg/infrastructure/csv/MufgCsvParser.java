package kakeibo.contexts.imports.mufg.infrastructure.csv;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import kakeibo.contexts.imports.mufg.domain.MufgCsvParseResult;
import kakeibo.contexts.imports.mufg.domain.MufgCsvRow;
import kakeibo.contexts.imports.mufg.domain.MufgSourceNormalizer;
import org.springframework.stereotype.Component;

/** Parses and validates MUFG Direct CSV bank statements in Windows-31J encoding. */
@Component
public class MufgCsvParser {

    private static final Charset CP932 = Charset.forName("Windows-31J");
    private static final List<String> EXPECTED_HEADERS =
            List.of("日付", "摘要", "摘要内容", "支払い金額", "預かり金額", "差引残高", "メモ", "未資金化区分", "入払区分");

    private static final Set<String> OUTFLOW_DIRECTIONS = Set.of("支払い", "振替支払い");
    private static final Set<String> INFLOW_DIRECTIONS = Set.of("入金", "振替入金");

    private final MufgSourceNormalizer canonicalizer = new MufgSourceNormalizer();

    /** Parses the raw CSV bytes, validates headers, maps rows, and checks running balances. */
    public MufgCsvParseResult parse(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new MufgCsvParseException("MUFG_CSV_HEADER_MISMATCH", "CSV content is empty");
        }

        byte[] stripped = stripBom(bytes);
        String content;
        try {
            content = new String(stripped, CP932);
        } catch (Exception e) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_ENCODING_UNSUPPORTED", "Could not decode CP932: " + e.getMessage(), null, e);
        }

        List<List<String>> records = parseCsv(content);
        if (records.isEmpty()) {
            throw new MufgCsvParseException("MUFG_CSV_HEADER_MISMATCH", "No header row found");
        }

        List<String> headers = records.get(0);
        validateHeaders(headers);

        List<MufgCsvRow> rows = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        BigDecimal previousBalance = null;

        for (int i = 1; i < records.size(); i++) {
            List<String> record = records.get(i);
            if (record.isEmpty() || (record.size() == 1 && record.get(0).isBlank())) {
                continue; // skip trailing blank lines
            }
            int rowNumber = i;
            if (record.size() != EXPECTED_HEADERS.size()) {
                throw new MufgCsvParseException(
                        "MUFG_CSV_INVALID_ROW",
                        "Row "
                                + rowNumber
                                + " has "
                                + record.size()
                                + " columns, expected "
                                + EXPECTED_HEADERS.size(),
                        rowNumber);
            }

            MufgCsvRow row = parseRow(rowNumber, record);
            rows.add(row);

            // Validate running balance continuity
            if (previousBalance != null && row.runningBalance() != null) {
                BigDecimal payment = row.paymentAmount() != null ? row.paymentAmount() : BigDecimal.ZERO;
                BigDecimal deposit = row.depositAmount() != null ? row.depositAmount() : BigDecimal.ZERO;
                BigDecimal expectedBalance = previousBalance.subtract(payment).add(deposit);
                if (expectedBalance.compareTo(row.runningBalance()) != 0) {
                    warnings.add(
                            "MUFG_BALANCE_MISMATCH: Row "
                                    + rowNumber
                                    + " running balance is "
                                    + row.runningBalance()
                                    + ", expected "
                                    + expectedBalance);
                }
            }
            previousBalance = row.runningBalance();

            // Check non-empty funds status
            if (row.fundsStatus() != null && !row.fundsStatus().isBlank()) {
                warnings.add("Row " + rowNumber + " has non-empty funds status: " + row.fundsStatus());
            }
        }

        return new MufgCsvParseResult(rows, warnings);
    }

    private void validateHeaders(List<String> headers) {
        if (headers.size() != EXPECTED_HEADERS.size()) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_HEADER_MISMATCH",
                    "Expected " + EXPECTED_HEADERS.size() + " headers, got " + headers.size());
        }
        for (int i = 0; i < EXPECTED_HEADERS.size(); i++) {
            String expected = EXPECTED_HEADERS.get(i);
            String actual = headers.get(i).trim();
            if (!expected.equals(actual)) {
                throw new MufgCsvParseException(
                        "MUFG_CSV_HEADER_MISMATCH",
                        "Header mismatch at column "
                                + (i + 1)
                                + ": expected '"
                                + expected
                                + "', got '"
                                + actual
                                + "'");
            }
        }
    }

    private MufgCsvRow parseRow(int rowNumber, List<String> fields) {
        String rawDate = fields.get(0).trim();
        String summary = fields.get(1).trim();
        String details = fields.get(2).trim();
        String rawPayment = fields.get(3).trim();
        String rawDeposit = fields.get(4).trim();
        String rawBalance = fields.get(5).trim();
        String memo = fields.get(6).trim();
        String fundsStatus = fields.get(7).trim();
        String direction = fields.get(8).trim();

        LocalDate txnDate = parseDate(rawDate, rowNumber);
        BigDecimal paymentAmount = parseAmount(rawPayment, rowNumber, "支払い金額");
        BigDecimal depositAmount = parseAmount(rawDeposit, rowNumber, "預かり金額");
        BigDecimal runningBalance = parseAmount(rawBalance, rowNumber, "差引残高");

        // Must have exactly one of payment or deposit
        if (paymentAmount == null && depositAmount == null) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_INVALID_ROW",
                    "Row " + rowNumber + " must have either payment or deposit amount",
                    rowNumber);
        }
        if (paymentAmount != null && depositAmount != null) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_INVALID_ROW",
                    "Row " + rowNumber + " cannot have both payment and deposit amounts",
                    rowNumber);
        }

        String baseDirection;
        BigDecimal amount;
        if (paymentAmount != null) {
            baseDirection = "expense";
            amount = paymentAmount;
            if (!OUTFLOW_DIRECTIONS.contains(direction)) {
                throw new MufgCsvParseException(
                        "MUFG_CSV_INVALID_ROW",
                        "Row " + rowNumber + " has payment amount but invalid direction: " + direction,
                        rowNumber);
            }
        } else {
            baseDirection = "income";
            amount = depositAmount;
            if (!INFLOW_DIRECTIONS.contains(direction)) {
                throw new MufgCsvParseException(
                        "MUFG_CSV_INVALID_ROW",
                        "Row " + rowNumber + " has deposit amount but invalid direction: " + direction,
                        rowNumber);
            }
        }

        String counterpartySource = !details.isEmpty() ? details : summary;
        String counterpartyName = canonicalizer.normalizeForDisplay(counterpartySource);

        return new MufgCsvRow(
                rowNumber,
                txnDate,
                summary.isEmpty() ? null : summary,
                details.isEmpty() ? null : details,
                paymentAmount,
                depositAmount,
                runningBalance,
                memo.isEmpty() ? null : memo,
                fundsStatus.isEmpty() ? null : fundsStatus,
                direction,
                amount,
                baseDirection,
                counterpartyName);
    }

    private LocalDate parseDate(String raw, int rowNumber) {
        if (raw == null || raw.isBlank()) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_INVALID_ROW", "Row " + rowNumber + " date is required", rowNumber);
        }
        String clean = raw.trim().replace('-', '/');
        String[] parts = clean.split("/");
        if (parts.length != 3) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_INVALID_ROW", "Row " + rowNumber + " invalid date: " + raw, rowNumber);
        }
        try {
            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            int day = Integer.parseInt(parts[2]);
            return LocalDate.of(year, month, day);
        } catch (Exception e) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_INVALID_ROW", "Row " + rowNumber + " invalid date: " + raw, rowNumber, e);
        }
    }

    private BigDecimal parseAmount(String raw, int rowNumber, String fieldName) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String clean = raw.trim().replace(",", "");
        try {
            BigDecimal bd = new BigDecimal(clean);
            if (bd.signum() < 0) {
                throw new MufgCsvParseException(
                        "MUFG_CSV_INVALID_ROW",
                        "Row " + rowNumber + " " + fieldName + " cannot be negative: " + raw,
                        rowNumber);
            }
            return bd;
        } catch (NumberFormatException e) {
            throw new MufgCsvParseException(
                    "MUFG_CSV_INVALID_ROW",
                    "Row " + rowNumber + " invalid number in " + fieldName + ": " + raw,
                    rowNumber,
                    e);
        }
    }

    private byte[] stripBom(byte[] bytes) {
        if (bytes.length >= 3
                && bytes[0] == (byte) 0xEF
                && bytes[1] == (byte) 0xBB
                && bytes[2] == (byte) 0xBF) {
            byte[] res = new byte[bytes.length - 3];
            System.arraycopy(bytes, 3, res, 0, res.length);
            return res;
        }
        if (bytes.length >= 2 && bytes[0] == (byte) 0xFE && bytes[1] == (byte) 0xFF) {
            byte[] res = new byte[bytes.length - 2];
            System.arraycopy(bytes, 2, res, 0, res.length);
            return res;
        }
        if (bytes.length >= 2 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xFE) {
            byte[] res = new byte[bytes.length - 2];
            System.arraycopy(bytes, 2, res, 0, res.length);
            return res;
        }
        return bytes;
    }

    private List<List<String>> parseCsv(String input) {
        List<List<String>> records = new ArrayList<>();
        List<String> currentRecord = new ArrayList<>();
        StringBuilder currentField = new StringBuilder();
        boolean inQuotes = false;
        int len = input.length();

        for (int i = 0; i < len; i++) {
            char c = input.charAt(i);

            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < len && input.charAt(i + 1) == '"') {
                        currentField.append('"');
                        i++; // skip escaped quote
                    } else {
                        inQuotes = false;
                    }
                } else {
                    currentField.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    currentRecord.add(currentField.toString());
                    currentField.setLength(0);
                } else if (c == '\r') {
                    if (i + 1 < len && input.charAt(i + 1) == '\n') {
                        i++;
                    }
                    currentRecord.add(currentField.toString());
                    currentField.setLength(0);
                    records.add(currentRecord);
                    currentRecord = new ArrayList<>();
                } else if (c == '\n') {
                    currentRecord.add(currentField.toString());
                    currentField.setLength(0);
                    records.add(currentRecord);
                    currentRecord = new ArrayList<>();
                } else {
                    currentField.append(c);
                }
            }
        }

        if (currentField.length() > 0 || !currentRecord.isEmpty()) {
            currentRecord.add(currentField.toString());
            records.add(currentRecord);
        }

        return records;
    }
}
