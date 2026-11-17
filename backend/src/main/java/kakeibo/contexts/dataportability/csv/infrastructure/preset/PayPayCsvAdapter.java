package kakeibo.contexts.dataportability.csv.infrastructure.preset;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kakeibo.contexts.dataportability.csv.application.CsvConfigurationException;
import kakeibo.contexts.dataportability.csv.application.CsvPresetAdapter;
import kakeibo.contexts.dataportability.csv.domain.CsvHeaderMatch;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow;
import kakeibo.contexts.dataportability.csv.domain.CsvParsedRow.AccountCreationHint;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor;
import kakeibo.contexts.dataportability.csv.domain.CsvPresetDescriptor.CsvPresetOptionSpec;
import kakeibo.contexts.dataportability.csv.domain.CsvRawRow;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link CsvPresetAdapter} for PayPay transaction history CSV exports in Japanese and English.
 */
@Component
public class PayPayCsvAdapter implements CsvPresetAdapter {

    public static final String PRESET_ID = "PAYPAY";
    public static final int SCHEMA_VERSION = 1;
    public static final String ACCOUNT_MODE_SINGLE = "SINGLE_ACCOUNT";
    public static final String ACCOUNT_MODE_BY_METHOD = "BY_METHOD";
    public static final String REASON_FILTERED_TOP_UP = "filtered_top_up";
    public static final String REASON_FILTERED_POINT = "filtered_point_transaction";
    public static final String REASON_AMBIGUOUS_ROW_IDENTITY = "ambiguous_paypay_row_identity";

    private static final DateTimeFormatter PAYPAY_TIMESTAMP_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm:ss", Locale.ROOT)
                    .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter ISO_TIMESTAMP_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss", Locale.ROOT);
    private static final Pattern POSITIVE_YEN_PATTERN =
            Pattern.compile("^(?:\\d{1,3}(?:,\\d{3})+|\\d+)$");
    private static final Pattern METHOD_AMOUNT_SUFFIX_PATTERN =
            Pattern.compile(
                    "^(?<methodLabel>.*?)\\s*\\([0-9,]+\\s*(?:円|yen|jpy)\\)\\s*$",
                    Pattern.CASE_INSENSITIVE);
    private static final int DIAGNOSTIC_MATCH_THRESHOLD = 6;

    // Canonical column roles
    private static final String COL_DATE = "date";
    private static final String COL_OUTGOING = "outgoing";
    private static final String COL_INCOMING = "incoming";
    private static final String COL_TYPE = "type";
    private static final String COL_BUSINESS = "business";
    private static final String COL_METHOD = "method";
    private static final String COL_TX_ID = "txId";

    private static final Map<String, String> JP_REQUIRED_HEADERS =
            Map.of(
                    "取引日", COL_DATE,
                    "出金金額（円）", COL_OUTGOING,
                    "入金金額（円）", COL_INCOMING,
                    "取引内容", COL_TYPE,
                    "取引先", COL_BUSINESS,
                    "取引方法", COL_METHOD,
                    "取引番号", COL_TX_ID);

    private static final Map<String, String> EN_REQUIRED_HEADERS =
            Map.of(
                    "date & time", COL_DATE,
                    "amount outgoing (yen)", COL_OUTGOING,
                    "amount incoming (yen)", COL_INCOMING,
                    "transaction type", COL_TYPE,
                    "business name", COL_BUSINESS,
                    "method", COL_METHOD,
                    "transaction id", COL_TX_ID);

    private static final List<String> JP_HEADER_DISPLAY_ORDER =
            List.of(
                    "取引日",
                    "出金金額（円）",
                    "入金金額（円）",
                    "取引内容",
                    "取引先",
                    "取引方法",
                    "取引番号");

    private static final List<String> EN_HEADER_DISPLAY_ORDER =
            List.of(
                    "Date & Time",
                    "Amount Outgoing (Yen)",
                    "Amount Incoming (Yen)",
                    "Transaction Type",
                    "Business Name",
                    "Method",
                    "Transaction ID");

    private final ObjectMapper objectMapper;

    /** Creates the PayPay CSV preset adapter. */
    public PayPayCsvAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public CsvPresetDescriptor descriptor() {
        return new CsvPresetDescriptor(
                PRESET_ID,
                SCHEMA_VERSION,
                "PayPay (JP / EN)",
                "Lịch sử giao dịch CSV xuất từ PayPay (tiếng Nhật hoặc tiếng Anh, UTF-8).",
                List.of("UTF-8"),
                List.of(","),
                List.of(
                        new CsvPresetOptionSpec(
                                "accountMode",
                                "Chế độ tài khoản",
                                "Ghi toàn bộ vào một tài khoản hoặc tách theo phương thức thanh toán.",
                                "enum",
                                ACCOUNT_MODE_SINGLE),
                        new CsvPresetOptionSpec(
                                "includePointTransactions",
                                "Bao gồm biến động điểm PayPay",
                                "Ghi nhận thêm các dòng nhận, đầu tư, thu hồi và hết hạn PayPay Point.",
                                "boolean",
                                Boolean.FALSE)));
    }

    @Override
    public CsvHeaderMatch match(List<String> headers) {
        if (headers == null || headers.isEmpty()) {
            return CsvHeaderMatch.notMatched();
        }

        Map<String, Integer> jpCounts = countRequired(headers, JP_REQUIRED_HEADERS, false);
        Map<String, Integer> enCounts = countRequired(headers, EN_REQUIRED_HEADERS, true);

        int jpDistinct = countPresentDistinct(jpCounts);
        int enDistinct = countPresentDistinct(enCounts);

        if (jpDistinct > 0 && enDistinct > 0) {
            return CsvHeaderMatch.invalidHeader(
                    null,
                    List.of(),
                    List.of(),
                    "PAYPAY_MIXED_LANGUAGE_HEADERS",
                    "File PayPay đang trộn lẫn tiêu đề tiếng Nhật và tiếng Anh. Vui lòng dùng một ngôn ngữ header.");
        }

        if (jpDistinct > 0) {
            return evaluateHeaderSet("JP", JP_HEADER_DISPLAY_ORDER, JP_REQUIRED_HEADERS, jpCounts, false);
        }
        if (enDistinct > 0) {
            return evaluateHeaderSet("EN", EN_HEADER_DISPLAY_ORDER, EN_REQUIRED_HEADERS, enCounts, true);
        }

        return CsvHeaderMatch.notMatched();
    }

    @Override
    public Map<String, Object> validateOptions(Map<String, Object> rawOptions) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        String mode = ACCOUNT_MODE_SINGLE;
        if (rawOptions != null && rawOptions.get("accountMode") != null) {
            String rawMode = String.valueOf(rawOptions.get("accountMode")).trim().toUpperCase(Locale.ROOT);
            if (!ACCOUNT_MODE_SINGLE.equals(rawMode) && !ACCOUNT_MODE_BY_METHOD.equals(rawMode)) {
                throw new CsvConfigurationException(
                        "CSV_INVALID_CONFIGURATION",
                        "Invalid PayPay accountMode: " + rawOptions.get("accountMode"),
                        Map.of("field", "accountMode"));
            }
            mode = rawMode;
        }
        normalized.put("accountMode", mode);

        boolean includePoints = false;
        if (rawOptions != null && rawOptions.get("includePointTransactions") != null) {
            Object rawInclude = rawOptions.get("includePointTransactions");
            if (rawInclude instanceof Boolean b) {
                includePoints = b;
            } else {
                String text = String.valueOf(rawInclude).trim().toLowerCase(Locale.ROOT);
                if ("true".equals(text)) {
                    includePoints = true;
                } else if ("false".equals(text)) {
                    includePoints = false;
                } else {
                    throw new CsvConfigurationException(
                            "CSV_INVALID_CONFIGURATION",
                            "Invalid includePointTransactions flag: " + rawInclude,
                            Map.of("field", "includePointTransactions"));
                }
            }
        }
        normalized.put("includePointTransactions", includePoints);

        Map<String, String> methodAccountIds = new LinkedHashMap<>();
        if (rawOptions != null && rawOptions.get("methodAccountIds") != null) {
            Object rawMap = rawOptions.get("methodAccountIds");
            if (!(rawMap instanceof Map<?, ?> map)) {
                throw new CsvConfigurationException(
                        "CSV_INVALID_CONFIGURATION",
                        "methodAccountIds must be an object mapping methodKey to accountId",
                        Map.of("field", "methodAccountIds"));
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    String val = String.valueOf(entry.getValue()).trim();
                    if (!val.isEmpty()) {
                        methodAccountIds.put(String.valueOf(entry.getKey()).trim(), val);
                    }
                }
            }
        }
        normalized.put("methodAccountIds", methodAccountIds);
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

        boolean isEnglish = "EN".equals(headerMatch.variant());
        Map<String, Integer> roleIndices =
                buildRoleIndices(headers, isEnglish ? EN_REQUIRED_HEADERS : JP_REQUIRED_HEADERS, isEnglish);

        String rawDate = getCell(row.cells(), roleIndices.get(COL_DATE));
        String rawOutgoing = getCell(row.cells(), roleIndices.get(COL_OUTGOING));
        String rawIncoming = getCell(row.cells(), roleIndices.get(COL_INCOMING));
        String rawType = getCell(row.cells(), roleIndices.get(COL_TYPE));
        String rawBusiness = getCell(row.cells(), roleIndices.get(COL_BUSINESS));
        String rawMethod = getCell(row.cells(), roleIndices.get(COL_METHOD));
        String rawTxId = getCell(row.cells(), roleIndices.get(COL_TX_ID));

        MethodClassification method = classifyMethod(rawMethod);
        String counterparty = normalizeBlankOrDash(rawBusiness);

        // Step 1: Validate strict timestamp (uuuu/MM/dd HH:mm:ss)
        LocalDateTime timestamp = parseTimestamp(rawDate);
        if (timestamp == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    null,
                    null,
                    null,
                    method.displayLabel(),
                    null,
                    null,
                    counterparty,
                    "invalid_date",
                    row.rawLine());
        }

        // Step 2: Validate transaction type token
        PayPayToken token = PayPayToken.fromRaw(rawType);
        if (token == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    timestamp.toLocalDate(),
                    null,
                    null,
                    method.displayLabel(),
                    null,
                    null,
                    counterparty,
                    "unsupported_paypay_type",
                    row.rawLine());
        }

        // Step 3: Validate positive integer JPY amount and direction consistency
        ParsedPayPayAmount parsedAmount = parseAmounts(rawOutgoing, rawIncoming);
        if (parsedAmount == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    timestamp.toLocalDate(),
                    null,
                    null,
                    method.displayLabel(),
                    null,
                    null,
                    counterparty,
                    "invalid_amount",
                    row.rawLine());
        }
        if (parsedAmount.direction() != token.direction()) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    timestamp.toLocalDate(),
                    parsedAmount.amount(),
                    null,
                    method.displayLabel(),
                    null,
                    null,
                    counterparty,
                    "amount_direction_mismatch",
                    row.rawLine());
        }

        // Step 4: Validate provider Transaction ID
        String txId = normalizeBlankOrDash(rawTxId);
        if (txId == null) {
            return CsvParsedRow.invalid(
                    row.rowNumber(),
                    timestamp.toLocalDate(),
                    parsedAmount.amount(),
                    null,
                    method.displayLabel(),
                    null,
                    null,
                    counterparty,
                    "missing_provider_transaction_id",
                    row.rawLine());
        }

        // Step 5: Apply business filters (Top-Up and optional PayPay Point movements)
        if (token == PayPayToken.TOP_UP) {
            return CsvParsedRow.filtered(row.rowNumber(), REASON_FILTERED_TOP_UP, row.rawLine());
        }
        boolean includePoints =
                Boolean.TRUE.equals(
                        normalizedOptions != null ? normalizedOptions.get("includePointTransactions") : null);
        if (token.isPointMovement() && !includePoints) {
            return CsvParsedRow.filtered(row.rowNumber(), REASON_FILTERED_POINT, row.rawLine());
        }

        // Step 6: Compute canonical dedupe key and return candidate row
        TransactionType ledgerType =
                token.direction() == Direction.OUTGOING ? TransactionType.EXPENSE : TransactionType.INCOME;
        String isoTimestamp = timestamp.format(ISO_TIMESTAMP_FORMATTER);
        String dedupeKey = buildDedupeKey(txId, token, isoTimestamp, parsedAmount.direction(), parsedAmount.amount());

        return CsvParsedRow.candidate(
                row.rowNumber(),
                timestamp.toLocalDate(),
                isoTimestamp,
                parsedAmount.amount(),
                ledgerType,
                Currency.JPY,
                method.methodKey(),
                method.displayLabel(),
                method.creationHint(),
                null,
                null,
                counterparty,
                null,
                "paypay",
                txId,
                dedupeKey,
                row.rawLine());
    }

    /**
     * Inspects all valid rows in a PayPay file to summarize observed payment methods and their
     * default vs. point-included occurrence counts for UI configuration.
     */
    public List<PayPayMethodObservation> inspectMethods(List<CsvRawRow> rows, List<String> headers) {
        Map<String, PayPayMethodAccumulator> accumulators = new LinkedHashMap<>();
        Map<String, Object> withPointsOpts = Map.of("includePointTransactions", true);

        for (CsvRawRow row : rows) {
            CsvParsedRow parsedWithPoints = parse(row, headers, withPointsOpts);
            if (parsedWithPoints.outcome() != CsvParsedRow.Outcome.CANDIDATE) {
                continue;
            }
            String methodKey = parsedWithPoints.sourceAccountRef();
            PayPayMethodAccumulator acc =
                    accumulators.computeIfAbsent(
                            methodKey,
                            k ->
                                    new PayPayMethodAccumulator(
                                            k,
                                            parsedWithPoints.sourceAccountLabel(),
                                            parsedWithPoints.accountCreationHint()));

            CsvParsedRow parsedDefault = parse(row, headers, Map.of("includePointTransactions", false));
            if (parsedDefault.outcome() == CsvParsedRow.Outcome.CANDIDATE) {
                acc.defaultCount++;
            } else {
                acc.pointOnlyCount++;
            }
        }

        return accumulators.values().stream()
                .map(
                        a ->
                                new PayPayMethodObservation(
                                        a.methodKey,
                                        a.displayLabel,
                                        a.creationHint.autoCreatable(),
                                        a.creationHint.combinedSource(),
                                        a.creationHint.accountType() != null
                                                ? a.creationHint.accountType().value()
                                                : null,
                                        a.creationHint.accountProvider() != null
                                                ? a.creationHint.accountProvider().key()
                                                : null,
                                        a.defaultCount,
                                        a.defaultCount + a.pointOnlyCount))
                .toList();
    }

    /** Classifies a raw PayPay {@code Method} / {@code 取引方法} value into canonical identity and hints. */
    public static MethodClassification classifyMethod(String rawMethod) {
        String normalizedRaw = normalizeBlankOrDash(rawMethod);
        if (normalizedRaw == null) {
            return new MethodClassification(
                    "UNSPECIFIED", "-", AccountCreationHint.explicitOnly(false));
        }

        List<String> parts = splitCombinedMethodParts(normalizedRaw);
        if (parts.size() > 1) {
            TreeSet<String> partKeys = new TreeSet<>();
            List<String> cleanLabels = new ArrayList<>();
            for (String part : parts) {
                String stripped = stripAmountParentheses(part);
                MethodClassification single = classifySingleMethod(stripped);
                partKeys.add(single.methodKey());
                cleanLabels.add(single.displayLabel());
            }
            String combinedKey = "COMBINED:" + String.join("+", partKeys);
            String combinedLabel = String.join(" + ", cleanLabels);
            return new MethodClassification(
                    combinedKey, combinedLabel, AccountCreationHint.explicitOnly(true));
        }

        return classifySingleMethod(stripAmountParentheses(normalizedRaw));
    }

    private static MethodClassification classifySingleMethod(String rawSingle) {
        String trimmed = rawSingle.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);

        if ("paypay残高".equals(lower) || "paypay balance".equals(lower)) {
            return new MethodClassification(
                    "PAYPAY_BALANCE",
                    trimmed,
                    AccountCreationHint.autoCreatable(
                            AccountType.EWALLET, AccountProvider.PAYPAY, trimmed));
        }
        if ("paypayポイント".equals(lower) || "paypay point".equals(lower)) {
            return new MethodClassification(
                    "PAYPAY_POINT",
                    trimmed,
                    AccountCreationHint.autoCreatable(
                            AccountType.EWALLET, AccountProvider.PAYPAY, trimmed));
        }
        if (trimmed.startsWith("PayPayカード")) {
            String suffix = normalizeCardSuffix(trimmed.substring("PayPayカード".length()));
            if (!suffix.isEmpty()) {
                return new MethodClassification(
                        "PAYPAY_CARD:" + suffix,
                        trimmed,
                        AccountCreationHint.autoCreatable(AccountType.CARD, null, trimmed));
            }
        }
        if (lower.startsWith("paypay card")) {
            String suffix = normalizeCardSuffix(trimmed.substring("paypay card".length()));
            if (!suffix.isEmpty()) {
                return new MethodClassification(
                        "PAYPAY_CARD:" + suffix,
                        trimmed,
                        AccountCreationHint.autoCreatable(AccountType.CARD, null, trimmed));
            }
        }
        if (trimmed.startsWith("クレジット")) {
            String suffix = normalizeCardSuffix(trimmed.substring("クレジット".length()));
            if (!suffix.isEmpty()) {
                return new MethodClassification(
                        "CREDIT:" + suffix,
                        trimmed,
                        AccountCreationHint.autoCreatable(AccountType.CARD, null, trimmed));
            }
        }
        if (lower.startsWith("credit")) {
            String suffix = normalizeCardSuffix(trimmed.substring("credit".length()));
            if (!suffix.isEmpty()) {
                return new MethodClassification(
                        "CREDIT:" + suffix,
                        trimmed,
                        AccountCreationHint.autoCreatable(AccountType.CARD, null, trimmed));
            }
        }

        return new MethodClassification(
                "OTHER:" + lower, trimmed, AccountCreationHint.explicitOnly(false));
    }

    private static List<String> splitCombinedMethodParts(String raw) {
        if (!raw.contains(",")) {
            return List.of(raw);
        }
        // Only split when comma separates parenthesized components (e.g. "PayPayポイント (8円), PayPay残高 (3,642円)")
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '(' || c == '（') {
                depth++;
            } else if ((c == ')' || c == '）') && depth > 0) {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(raw.substring(start, i).trim());
                start = i + 1;
            }
        }
        parts.add(raw.substring(start).trim());
        boolean allLookLikeComponents =
                parts.size() > 1
                        && parts.stream()
                                .allMatch(p -> METHOD_AMOUNT_SUFFIX_PATTERN.matcher(p).matches());
        return allLookLikeComponents ? parts : List.of(raw);
    }

    private static String stripAmountParentheses(String part) {
        Matcher methodAmountMatcher = METHOD_AMOUNT_SUFFIX_PATTERN.matcher(part.trim());
        return methodAmountMatcher.matches()
                ? methodAmountMatcher.group("methodLabel").trim()
                : part.trim();
    }

    private static String normalizeCardSuffix(String rawSuffix) {
        return rawSuffix.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    private String buildDedupeKey(
            String txId,
            PayPayToken token,
            String isoTimestamp,
            Direction direction,
            BigDecimal amount) {
        try {
            List<String> payload =
                    List.of(
                            txId,
                            token.name(),
                            isoTimestamp,
                            direction.name() + ":" + amount.toPlainString());
            byte[] jsonBytes = objectMapper.writeValueAsBytes(payload);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(jsonBytes);
            return "paypay-csv:v1:" + HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private LocalDateTime parseTimestamp(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(raw.trim(), PAYPAY_TIMESTAMP_FORMATTER);
        } catch (Exception ignored) {
            return null;
        }
    }

    private ParsedPayPayAmount parseAmounts(String rawOutgoing, String rawIncoming) {
        String out = normalizeBlankOrDash(rawOutgoing);
        String in = normalizeBlankOrDash(rawIncoming);

        if ((out == null && in == null) || (out != null && in != null)) {
            return null;
        }

        if (out != null) {
            BigDecimal value = parsePositiveYen(out);
            return value == null ? null : new ParsedPayPayAmount(Direction.OUTGOING, value);
        }

        BigDecimal value = parsePositiveYen(in);
        return value == null ? null : new ParsedPayPayAmount(Direction.INCOMING, value);
    }

    private BigDecimal parsePositiveYen(String raw) {
        if (!POSITIVE_YEN_PATTERN.matcher(raw).matches()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(raw.replace(",", ""));
            return value.compareTo(BigDecimal.ZERO) > 0 ? value : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private Map<String, Integer> countRequired(
            List<String> headers, Map<String, String> requiredMap, boolean caseInsensitive) {
        Map<String, Integer> counts = new HashMap<>();
        for (String role : requiredMap.values()) {
            counts.put(role, 0);
        }
        for (String h : headers) {
            String key = normalizeHeader(h, caseInsensitive);
            String role = requiredMap.get(key);
            if (role != null) {
                counts.put(role, counts.get(role) + 1);
            }
        }
        return counts;
    }

    private int countPresentDistinct(Map<String, Integer> counts) {
        int distinct = 0;
        for (int c : counts.values()) {
            if (c > 0) {
                distinct++;
            }
        }
        return distinct;
    }

    private CsvHeaderMatch evaluateHeaderSet(
            String variant,
            List<String> displayHeaders,
            Map<String, String> requiredMap,
            Map<String, Integer> counts,
            boolean caseInsensitive) {
        List<String> missing = new ArrayList<>();
        List<String> duplicates = new ArrayList<>();
        for (String displayHeader : displayHeaders) {
            String role = requiredMap.get(normalizeHeader(displayHeader, caseInsensitive));
            int count = counts.getOrDefault(role, 0);
            if (count == 0) {
                missing.add(displayHeader);
            } else if (count > 1) {
                duplicates.add(displayHeader);
            }
        }

        if (missing.isEmpty() && duplicates.isEmpty()) {
            return CsvHeaderMatch.matched(variant);
        }

        int presentDistinct = displayHeaders.size() - missing.size();
        if (presentDistinct >= DIAGNOSTIC_MATCH_THRESHOLD || !duplicates.isEmpty()) {
            return CsvHeaderMatch.invalidHeader(
                    variant,
                    missing,
                    duplicates,
                    "PAYPAY_INVALID_HEADER",
                    "Header PayPay ("
                            + variant
                            + ") thiếu hoặc lặp cột bắt buộc. Kiểm tra lại file xuất trực tiếp từ PayPay.");
        }

        return CsvHeaderMatch.notMatched();
    }

    private Map<String, Integer> buildRoleIndices(
            List<String> headers, Map<String, String> requiredMap, boolean caseInsensitive) {
        Map<String, Integer> indices = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String role = requiredMap.get(normalizeHeader(headers.get(i), caseInsensitive));
            if (role != null) {
                indices.put(role, i);
            }
        }
        return indices;
    }

    private String normalizeHeader(String raw, boolean caseInsensitive) {
        String trimmed = raw == null ? "" : raw.trim();
        return caseInsensitive ? trimmed.toLowerCase(Locale.ROOT) : trimmed;
    }

    private String getCell(List<String> cells, Integer index) {
        if (index == null || index < 0 || index >= cells.size()) {
            return null;
        }
        return cells.get(index);
    }

    private static String normalizeBlankOrDash(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "-".equals(trimmed)) {
            return null;
        }
        return trimmed;
    }

    /** Normalized PayPay transaction classification tokens across Japanese and English exports. */
    public enum PayPayToken {
        PAYMENT(Direction.OUTGOING, false),
        MONEY_SENT(Direction.OUTGOING, false),
        MONEY_RECEIVED(Direction.INCOMING, false),
        REFUND(Direction.INCOMING, false),
        BILL_PAYMENT(Direction.OUTGOING, false),
        TOP_UP(Direction.INCOMING, false),
        POINTS_EARNED(Direction.INCOMING, true),
        INVESTED(Direction.OUTGOING, true),
        POINTS_REMOVED(Direction.OUTGOING, true),
        POINTS_EXPIRED(Direction.OUTGOING, true);

        private final Direction direction;
        private final boolean pointMovement;

        PayPayToken(Direction direction, boolean pointMovement) {
            this.direction = direction;
            this.pointMovement = pointMovement;
        }

        public Direction direction() {
            return direction;
        }

        public boolean isPointMovement() {
            return pointMovement;
        }

        /** Resolves a raw JP or EN PayPay transaction type cell into a canonical token. */
        public static PayPayToken fromRaw(String raw) {
            if (raw == null) {
                return null;
            }
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            return switch (trimmed) {
                case "支払い" -> PAYMENT;
                case "送った金額" -> MONEY_SENT;
                case "受け取った金額" -> MONEY_RECEIVED;
                case "返金" -> REFUND;
                case "請求書払い" -> BILL_PAYMENT;
                case "チャージ" -> TOP_UP;
                case "ポイント、残高の獲得" -> POINTS_EARNED;
                case "ポイント、残高の取消" -> POINTS_REMOVED;
                case "期間限定ポイントの期限切れ" -> POINTS_EXPIRED;
                default -> fromEnglishRaw(trimmed.toLowerCase(Locale.ROOT));
            };
        }

        private static PayPayToken fromEnglishRaw(String lower) {
            return switch (lower) {
                case "payment" -> PAYMENT;
                case "money sent" -> MONEY_SENT;
                case "money received" -> MONEY_RECEIVED;
                case "refund" -> REFUND;
                case "top-up" -> TOP_UP;
                case "points, balance earned" -> POINTS_EARNED;
                case "invested" -> INVESTED;
                case "points, balance removed" -> POINTS_REMOVED;
                default -> null;
            };
        }
    }

    /** Cashflow direction of a PayPay row. */
    public enum Direction {
        OUTGOING,
        INCOMING
    }

    private record ParsedPayPayAmount(Direction direction, BigDecimal amount) {}

    /** Canonical classification of a PayPay {@code Method} cell. */
    public record MethodClassification(
            String methodKey, String displayLabel, AccountCreationHint creationHint) {}

    /** Summary of an observed method in a PayPay file used to drive UI configuration. */
    public record PayPayMethodObservation(
            String methodKey,
            String displayLabel,
            boolean autoCreatable,
            boolean combinedSource,
            String suggestedAccountType,
            String suggestedProvider,
            int defaultRowCount,
            int withPointsRowCount) {}

    private static final class PayPayMethodAccumulator {
        private final String methodKey;
        private final String displayLabel;
        private final AccountCreationHint creationHint;
        private int defaultCount;
        private int pointOnlyCount;

        private PayPayMethodAccumulator(
                String methodKey, String displayLabel, AccountCreationHint creationHint) {
            this.methodKey = methodKey;
            this.displayLabel = displayLabel;
            this.creationHint = creationHint;
        }
    }
}
