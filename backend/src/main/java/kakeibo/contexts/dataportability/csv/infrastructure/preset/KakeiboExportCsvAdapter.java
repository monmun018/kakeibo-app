package kakeibo.contexts.dataportability.csv.infrastructure.preset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import kakeibo.contexts.dataportability.csv.application.CsvConfigurationException;
import kakeibo.contexts.dataportability.csv.application.CsvPresetAdapter;
import kakeibo.contexts.dataportability.csv.domain.CsvHeaderMatch;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow.AccountCreationHint;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
import kakeibo.contexts.dataportability.csv.domain.CsvRawRow;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Component;

/**
 * {@link CsvPresetAdapter} for CSV exports produced by Kakeibo's {@code CsvTransactionWriter}.
 */
@Component
public class KakeiboExportCsvAdapter implements CsvPresetAdapter {

    public static final String PRESET_ID = "KAKEIBO_EXPORT";
    public static final int SCHEMA_VERSION = 1;

    private static final DateTimeFormatter ISO_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT);
    private static final int DIAGNOSTIC_MATCH_THRESHOLD = 10;

    private static final List<String> REQUIRED_HEADERS =
            List.of(
                    "txn_date",
                    "type",
                    "amount",
                    "currency",
                    "account_name",
                    "to_account_name",
                    "category_name",
                    "counterparty",
                    "note",
                    "posting_status",
                    "origin_kind",
                    "origin_account_name",
                    "origin_transfer_direction",
                    "excluded_from_reporting");

    @Override
    public CsvPresetDescriptor descriptor() {
        return new CsvPresetDescriptor(
                PRESET_ID,
                SCHEMA_VERSION,
                "Kakeibo Export",
                "File CSV xuất từ chức năng Export dữ liệu của Kakeibo (UTF-8).",
                List.of("UTF-8"),
                List.of(","),
                List.of());
    }

    @Override
    public CsvHeaderMatch match(List<String> headers) {
        if (headers == null || headers.isEmpty()) {
            return CsvHeaderMatch.notMatched();
        }

        Map<String, Integer> counts = new HashMap<>();
        for (String req : REQUIRED_HEADERS) {
            counts.put(req, 0);
        }

        for (String h : headers) {
            String normalized = normalizeHeader(h);
            if (counts.containsKey(normalized)) {
                counts.put(normalized, counts.get(normalized) + 1);
            }
        }

        List<String> missing = new ArrayList<>();
        List<String> duplicates = new ArrayList<>();
        for (String req : REQUIRED_HEADERS) {
            int c = counts.getOrDefault(req, 0);
            if (c == 0) {
                missing.add(req);
            } else if (c > 1) {
                duplicates.add(req);
            }
        }

        if (missing.isEmpty() && duplicates.isEmpty()) {
            return CsvHeaderMatch.matched("STANDARD");
        }

        int distinct = REQUIRED_HEADERS.size() - missing.size();
        if (distinct >= DIAGNOSTIC_MATCH_THRESHOLD || !duplicates.isEmpty()) {
            return CsvHeaderMatch.invalidHeader(
                    "STANDARD",
                    missing,
                    duplicates,
                    "KAKEIBO_EXPORT_INVALID_HEADER",
                    "Header Kakeibo Export thiếu hoặc lặp cột bắt buộc.");
        }

        return CsvHeaderMatch.notMatched();
    }

    @Override
    public Map<String, Object> validateOptions(Map<String, Object> rawOptions) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("accountMappings", normalizeUuidStringMap(rawOptions, "accountMappings"));
        normalized.put("categoryMappings", normalizeUuidStringMap(rawOptions, "categoryMappings"));
        return normalized;
    }

    @Override
    public CsvParsedRow parse(
            CsvRawRow row, List<String> headers, Map<String, Object> normalizedOptions) {
        CsvHeaderMatch headerMatch = match(headers);
        if (headerMatch.status() != CsvHeaderMatch.Status.MATCHED) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "invalid_header",
                    row.rawLine());
        }

        Map<String, Integer> indices = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            indices.put(normalizeHeader(headers.get(i)), i);
        }

        String rawDate = getCell(row.cells(), indices.get("txn_date"));
        String rawType = getCell(row.cells(), indices.get("type"));
        String rawAmount = getCell(row.cells(), indices.get("amount"));
        String rawCurrency = getCell(row.cells(), indices.get("currency"));
        String rawAccount = getCell(row.cells(), indices.get("account_name"));
        String rawToAccount = getCell(row.cells(), indices.get("to_account_name"));
        String rawCategory = getCell(row.cells(), indices.get("category_name"));
        String rawCounterparty = getCell(row.cells(), indices.get("counterparty"));
        String rawNote = getCell(row.cells(), indices.get("note"));
        String rawPostingStatus = getCell(row.cells(), indices.get("posting_status"));
        String rawOriginKind = getCell(row.cells(), indices.get("origin_kind"));
        String rawOriginAccount = getCell(row.cells(), indices.get("origin_account_name"));
        String rawOriginDir = getCell(row.cells(), indices.get("origin_transfer_direction"));
        String rawExcluded = getCell(row.cells(), indices.get("excluded_from_reporting"));

        String accountName = trimOrNull(rawAccount);
        String toAccountName = trimOrNull(rawToAccount);
        String categoryName = trimOrNull(rawCategory);
        String note = trimOrNull(rawNote);
        String counterparty = trimOrNull(rawCounterparty);

        // Step 1: Parse date, type, amount, currency early so error report stays informative
        LocalDate txnDate = parseIsoDate(rawDate);
        TransactionType type = parseType(rawType);
        BigDecimal amount = parsePositiveAmount(rawAmount);
        Currency currency = parseCurrency(rawCurrency);

        // Step 2: Reject non-posted or system-generated rows (e.g. account deletion transfers)
        String postingStatus = trimOrNull(rawPostingStatus);
        if (postingStatus == null || !"posted".equalsIgnoreCase(postingStatus)) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    txnDate,
                    amount,
                    type,
                    accountName,
                    toAccountName,
                    categoryName,
                    note,
                    "unsupported_posting_status",
                    row.rawLine());
        }

        if (isSystemOriginRow(rawOriginKind, rawOriginAccount, rawOriginDir, rawExcluded)) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    txnDate,
                    amount,
                    type,
                    accountName,
                    toAccountName,
                    categoryName,
                    note,
                    "system_origin_excluded",
                    row.rawLine());
        }

        // Step 3: Validate core transaction fields
        if (txnDate == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    null,
                    amount,
                    type,
                    accountName,
                    toAccountName,
                    categoryName,
                    note,
                    "invalid_date",
                    row.rawLine());
        }
        if (type == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    txnDate,
                    amount,
                    null,
                    accountName,
                    toAccountName,
                    categoryName,
                    note,
                    "unsupported_transaction_type",
                    row.rawLine());
        }
        if (amount == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    txnDate,
                    null,
                    type,
                    accountName,
                    toAccountName,
                    categoryName,
                    note,
                    "invalid_amount",
                    row.rawLine());
        }
        if (currency == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    txnDate,
                    amount,
                    type,
                    accountName,
                    toAccountName,
                    categoryName,
                    note,
                    "invalid_currency",
                    row.rawLine());
        }
        if (accountName == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    txnDate,
                    amount,
                    type,
                    null,
                    toAccountName,
                    categoryName,
                    note,
                    "missing_account",
                    row.rawLine());
        }
        if (type == TransactionType.TRANSFER && toAccountName == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    txnDate,
                    amount,
                    type,
                    accountName,
                    null,
                    categoryName,
                    note,
                    "transfer_missing_target_account",
                    row.rawLine());
        }

        return CsvParsedRow.candidate(
                row.rowNumber(),
                txnDate,
                null,
                amount,
                type,
                currency,
                accountName,
                accountName,
                AccountCreationHint.explicitOnly(false),
                type == TransactionType.TRANSFER ? toAccountName : null,
                type == TransactionType.TRANSFER ? null : categoryName,
                type == TransactionType.TRANSFER ? null : counterparty,
                note,
                "kakeibo_export",
                null,
                null,
                row.rawLine());
    }

    /** Builds the composite configuration mapping key for a Kakeibo Export category reference. */
    public static String buildCategoryMappingKey(TransactionType type, String categoryName) {
        return type.name().toLowerCase(Locale.ROOT) + ":" + categoryName;
    }

    /** Collects distinct account and typed category references required by valid export rows. */
    public KakeiboExportInspection inspectReferences(List<CsvRawRow> rows, List<String> headers) {
        Map<String, Set<String>> accountCurrencies = new LinkedHashMap<>();
        Map<String, KakeiboExportCategoryRef> categoryRefs = new LinkedHashMap<>();

        for (CsvRawRow row : rows) {
            CsvParsedRow parsed = parse(row, headers, Map.of());
            if (parsed.outcome() != CsvParsedRow.Outcome.CANDIDATE) {
                continue;
            }
            accountCurrencies
                    .computeIfAbsent(parsed.sourceAccountRef(), k -> new LinkedHashSet<>())
                    .add(parsed.currency().name());
            if (parsed.toAccountRef() != null) {
                accountCurrencies
                        .computeIfAbsent(parsed.toAccountRef(), k -> new LinkedHashSet<>())
                        .add(parsed.currency().name());
            }
            if (parsed.categoryRef() != null && parsed.type() != TransactionType.TRANSFER) {
                String typeToken = parsed.type().name().toLowerCase(Locale.ROOT);
                String mappingKey = buildCategoryMappingKey(parsed.type(), parsed.categoryRef());
                categoryRefs.putIfAbsent(
                        mappingKey,
                        new KakeiboExportCategoryRef(mappingKey, parsed.categoryRef(), typeToken));
            }
        }

        return new KakeiboExportInspection(accountCurrencies, List.copyOf(categoryRefs.values()));
    }

    private Map<String, String> normalizeUuidStringMap(Map<String, Object> rawOptions, String field) {
        Map<String, String> result = new LinkedHashMap<>();
        if (rawOptions == null || rawOptions.get(field) == null) {
            return result;
        }
        Object rawObj = rawOptions.get(field);
        if (!(rawObj instanceof Map<?, ?> map)) {
            throw new CsvConfigurationException(
                    "CSV_INVALID_CONFIGURATION",
                    field + " must be an object map",
                    Map.of("field", field));
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                String val = String.valueOf(entry.getValue()).trim();
                if (!val.isEmpty()) {
                    result.put(String.valueOf(entry.getKey()).trim(), val);
                }
            }
        }
        return result;
    }

    private boolean isSystemOriginRow(
            String rawOriginKind,
            String rawOriginAccount,
            String rawOriginDir,
            String rawExcluded) {
        String originKind = trimOrNull(rawOriginKind);
        if (originKind != null && !"regular".equalsIgnoreCase(originKind)) {
            return true;
        }
        if (trimOrNull(rawOriginAccount) != null || trimOrNull(rawOriginDir) != null) {
            return true;
        }
        String excluded = trimOrNull(rawExcluded);
        return excluded != null && !"false".equalsIgnoreCase(excluded);
    }

    private LocalDate parseIsoDate(String raw) {
        String trimmed = trimOrNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            return LocalDate.parse(trimmed, ISO_DATE_FORMATTER);
        } catch (Exception ignored) {
            return null;
        }
    }

    private TransactionType parseType(String raw) {
        String trimmed = trimOrNull(raw);
        if (trimmed == null) {
            return null;
        }
        return switch (trimmed.toLowerCase(Locale.ROOT)) {
            case "income" -> TransactionType.INCOME;
            case "expense" -> TransactionType.EXPENSE;
            case "transfer" -> TransactionType.TRANSFER;
            default -> null;
        };
    }

    private BigDecimal parsePositiveAmount(String raw) {
        String trimmed = trimOrNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            BigDecimal amount = new BigDecimal(trimmed);
            return amount.compareTo(BigDecimal.ZERO) > 0 ? amount : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private Currency parseCurrency(String raw) {
        String trimmed = trimOrNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            return Currency.of(trimmed);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String normalizeHeader(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private String getCell(List<String> cells, Integer index) {
        if (index == null || index < 0 || index >= cells.size()) {
            return null;
        }
        return cells.get(index);
    }

    private String trimOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Distinct category name and transaction type pair observed in valid Kakeibo Export rows. */
    public record KakeiboExportCategoryRef(
            String mappingKey, String name, String transactionType) {}

    /** Summarizes file account and typed category references observed across valid Kakeibo Export rows. */
    public record KakeiboExportInspection(
            Map<String, Set<String>> accountCurrencies,
            List<KakeiboExportCategoryRef> categoryRefs) {}
}
