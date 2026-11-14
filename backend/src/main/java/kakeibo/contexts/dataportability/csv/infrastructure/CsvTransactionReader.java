package kakeibo.contexts.dataportability.csv.infrastructure;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kakeibo.contexts.dataportability.csv.domain.CsvColumnMapping;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import org.springframework.stereotype.Component;

/** Parses and normalizes transaction records from raw CSV content based on column mapping. */
@Component
public class CsvTransactionReader {

    private static final Pattern WAREKI_REIWA_PATTERN =
            Pattern.compile("(?:令和|R)(\\d+)年(\\d+)月(\\d+)日?", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLEAN_AMOUNT_PATTERN = Pattern.compile("[^0-9.-]");

    /** Represents one parsed and validated transaction candidate row. */
    public record ParsedRow(
            int rowIndex,
            LocalDate txnDate,
            BigDecimal amount,
            TransactionType type,
            String accountName,
            String toAccountName,
            String categoryName,
            String counterparty,
            String note,
            String rawLine,
            boolean isValid,
            String errorReason) {}

    /** Parses all data rows from CSV bytes using the confirmed column mapping. */
    public List<ParsedRow> parse(
            byte[] bytes,
            Charset charset,
            char delimiter,
            CsvColumnMapping mapping,
            ColumnAutoDetector detector) {

        List<ParsedRow> results = new ArrayList<>();

        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), charset))) {

            String headerLine = reader.readLine();
            if (headerLine == null) {
                return results;
            }
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }

            List<String> headers = detector.parseLine(headerLine, delimiter);
            Map<String, Integer> headerIndices = new HashMap<>();
            for (int i = 0; i < headers.size(); i++) {
                headerIndices.put(headers.get(i).trim(), i);
            }

            String line;
            int lineIndex = 1;

            while ((line = reader.readLine()) != null) {
                lineIndex++;
                if (line.isBlank()) {
                    continue;
                }

                List<String> tokens = detector.parseLine(line, delimiter);
                ParsedRow parsed = parseRow(lineIndex, line, tokens, headerIndices, mapping);
                results.add(parsed);
            }
        } catch (Exception ex) {
            results.add(
                    new ParsedRow(
                            1,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            "",
                            false,
                            "File parse error: " + ex.getMessage()));
        }

        return results;
    }

    private ParsedRow parseRow(
            int rowIndex,
            String rawLine,
            List<String> tokens,
            Map<String, Integer> headerIndices,
            CsvColumnMapping mapping) {

        // Step 1: Extract field values
        String rawDate = getValue(tokens, headerIndices, mapping.txnDateColumn());
        String rawAmount = getValue(tokens, headerIndices, mapping.amountColumn());
        String rawIncome = getValue(tokens, headerIndices, mapping.incomeAmountColumn());
        String rawExpense = getValue(tokens, headerIndices, mapping.expenseAmountColumn());
        String rawType = getValue(tokens, headerIndices, mapping.typeColumn());
        String accountName = getValue(tokens, headerIndices, mapping.accountColumn());
        String toAccountName = getValue(tokens, headerIndices, mapping.toAccountColumn());
        String categoryName = getValue(tokens, headerIndices, mapping.categoryColumn());
        String counterparty = getValue(tokens, headerIndices, mapping.counterpartyColumn());
        String note = getValue(tokens, headerIndices, mapping.noteColumn());

        // Step 2: Validate and parse Date
        LocalDate date = parseDate(rawDate);
        if (date == null) {
            return new ParsedRow(
                    rowIndex,
                    null,
                    null,
                    null,
                    accountName,
                    toAccountName,
                    categoryName,
                    counterparty,
                    note,
                    rawLine,
                    false,
                    "invalid_date: '" + rawDate + "'");
        }

        // Step 3: Parse Amount and Type
        AmountAndType amountAndType = resolveAmountAndType(rawAmount, rawIncome, rawExpense, rawType);
        if (amountAndType == null
                || amountAndType.amount() == null
                || amountAndType.amount().compareTo(BigDecimal.ZERO) <= 0) {
            return new ParsedRow(
                    rowIndex,
                    date,
                    null,
                    null,
                    accountName,
                    toAccountName,
                    categoryName,
                    counterparty,
                    note,
                    rawLine,
                    false,
                    "invalid_amount: '"
                            + (rawAmount != null ? rawAmount : rawExpense != null ? rawExpense : rawIncome)
                            + "'");
        }

        // Step 4: Transfer validation
        if (amountAndType.type() == TransactionType.TRANSFER
                && (toAccountName == null || toAccountName.isBlank())) {
            return new ParsedRow(
                    rowIndex,
                    date,
                    amountAndType.amount(),
                    amountAndType.type(),
                    accountName,
                    toAccountName,
                    categoryName,
                    counterparty,
                    note,
                    rawLine,
                    false,
                    "transfer_missing_target_account");
        }

        return new ParsedRow(
                rowIndex,
                date,
                amountAndType.amount(),
                amountAndType.type(),
                accountName,
                toAccountName,
                categoryName,
                counterparty,
                note,
                rawLine,
                true,
                null);
    }

    private String getValue(List<String> tokens, Map<String, Integer> headerIndices, String colName) {
        if (colName == null || colName.isBlank()) return null;
        Integer idx = headerIndices.get(colName.trim());
        if (idx != null && idx < tokens.size()) {
            String val = tokens.get(idx).trim();
            return val.isEmpty() ? null : val;
        }
        return null;
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();

        // Check Wareki: 令和6年8月1日 -> 2024-08-01 (Reiwa 1 = 2019)
        Matcher warekiMatcher = WAREKI_REIWA_PATTERN.matcher(trimmed);
        if (warekiMatcher.find()) {
            String reiwaYearGroup = warekiMatcher.group(1); // Group 1: Reiwa year number
            String monthGroup = warekiMatcher.group(2); // Group 2: Month (1-12)
            String dayGroup = warekiMatcher.group(3); // Group 3: Day of month (1-31)
            int reiwaYear = Integer.parseInt(reiwaYearGroup);
            int year = 2018 + reiwaYear;
            int month = Integer.parseInt(monthGroup);
            int day = Integer.parseInt(dayGroup);
            return LocalDate.of(year, month, day);
        }

        // Common formats
        String[] patterns = {
            "yyyy-MM-dd", "yyyy/MM/dd", "yyyy.MM.dd", "yyyy/M/d", "yyyy-M-d", "dd/MM/yyyy", "M/d/yyyy"
        };

        for (String pattern : patterns) {
            try {
                return LocalDate.parse(trimmed, DateTimeFormatter.ofPattern(pattern));
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private record AmountAndType(BigDecimal amount, TransactionType type) {}

    private AmountAndType resolveAmountAndType(
            String rawAmount, String rawIncome, String rawExpense, String rawType) {

        // Dual columns: income vs expense
        if (rawExpense != null && !rawExpense.isBlank() && !rawExpense.equals("0")) {
            BigDecimal amount = parseAmount(rawExpense);
            if (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
                return new AmountAndType(amount, TransactionType.EXPENSE);
            }
        }

        if (rawIncome != null && !rawIncome.isBlank() && !rawIncome.equals("0")) {
            BigDecimal amount = parseAmount(rawIncome);
            if (amount != null && amount.compareTo(BigDecimal.ZERO) > 0) {
                return new AmountAndType(amount, TransactionType.INCOME);
            }
        }

        // Single amount column
        if (rawAmount != null && !rawAmount.isBlank()) {
            boolean isParenthesized = rawAmount.trim().startsWith("(") && rawAmount.trim().endsWith(")");
            BigDecimal amount = parseAmount(rawAmount);

            if (amount == null) {
                return null;
            }

            TransactionType type = parseType(rawType);

            if (isParenthesized || amount.compareTo(BigDecimal.ZERO) < 0) {
                // Negative amount implies EXPENSE if unspecified
                BigDecimal positive = amount.abs();
                return new AmountAndType(positive, type != null ? type : TransactionType.EXPENSE);
            } else {
                return new AmountAndType(amount, type != null ? type : TransactionType.EXPENSE);
            }
        }

        return null;
    }

    private BigDecimal parseAmount(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            String clean = CLEAN_AMOUNT_PATTERN.matcher(raw.replace(",", "")).replaceAll("");
            return new BigDecimal(clean);
        } catch (Exception ex) {
            return null;
        }
    }

    private TransactionType parseType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String lower = raw.trim().toLowerCase();
        if (lower.contains("transfer") || lower.contains("振替") || lower.contains("移動")) {
            return TransactionType.TRANSFER;
        }
        if (lower.contains("income") || lower.contains("収入") || lower.contains("入金")) {
            return TransactionType.INCOME;
        }
        if (lower.contains("expense") || lower.contains("支出") || lower.contains("出金")) {
            return TransactionType.EXPENSE;
        }
        return null;
    }
}
