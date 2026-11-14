package kakeibo.contexts.imports.mail.infrastructure.provider.mercari;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ParseFailed;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import kakeibo.contexts.imports.mail.application.port.UnsupportedMessageType;

/**
 * Strictly classifies and parses recognized Mercari and Merpay payment notification emails into
 * immutable import candidates.
 *
 * <p>Enforces exact extraction of transaction identifiers, merchant names, monetary values, Tokyo
 * timestamps, and explicit payment funding breakdowns. Rejects unknown email templates with {@link
 * UnsupportedMessageType} and fails closed with {@link ParseFailed} upon any syntactic or
 * contractual anomaly, missing required labels, ambiguous duplicates, or malformed numerical
 * amounts.
 */
public final class MercariMessageParser {
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private static final Pattern TRANSACTION_ID = Pattern.compile("(?m)^取引番号\\s*[:：]\\s*(\\S+)\\s*$");
    private static final Pattern PAYMENT_SUBJECT = Pattern.compile("^.+お支払いがありました$");
    private static final Pattern PAYMENT_METHOD =
            Pattern.compile("(?m)^(?:取引方法|決済方法)\\s*[:：]\\s*(\\S(?:.*\\S)?)\\s*$");
    private static final Pattern AMOUNT =
            Pattern.compile(
                    "(?m)^(?:取引金額合計|決済金額|ご利用金額|支払い金額(?:\\(税込\\)|（税込）)?)\\s*[:：]\\s*[￥¥]?\\s*([0-9,]+)(?:円)?\\s*$");
    private static final Pattern OCCURRED_AT =
            Pattern.compile(
                    "(?m)^(?:取引日時|決済日時|ご利用日時)\\s*[:：]\\s*(\\d{4})[/年](\\d{1,2})[/月](\\d{1,2})[日\\s]+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*$");
    private static final Pattern MERCHANT =
            Pattern.compile("(?m)^(?:店舗名|加盟店|ネットショップ)\\s*[:：]\\s*(\\S(?:.*\\S)?)\\s*$");
    private static final Pattern POINTS =
            Pattern.compile("(?m)^(?>(?:\\s*└\\s*)?ポイント)\\s*[:：]\\s*[￥¥P]?\\s*([0-9,]+)(?:円)?\\s*$");
    private static final Pattern BALANCE =
            Pattern.compile("(?m)^(?>(?:\\s*└\\s*)?残高)\\s*[:：]\\s*[￥¥]?\\s*([0-9,]+)(?:円)?\\s*$");
    private static final Pattern CREDIT =
            Pattern.compile("(?m)^(?>(?:\\s*└\\s*)?クレジット)\\s*[:：]\\s*[￥¥]?\\s*([0-9,]+)(?:円)?\\s*$");

    private static final Pattern HAS_POINTS = Pattern.compile("(?m)^(?>(?:\\s*└\\s*)?ポイント)\\s*[:：]");
    private static final Pattern HAS_BALANCE = Pattern.compile("(?m)^(?>(?:\\s*└\\s*)?残高)\\s*[:：]");
    private static final Pattern HAS_CREDIT = Pattern.compile("(?m)^(?>(?:\\s*└\\s*)?クレジット)\\s*[:：]");

    /**
     * Parses one trusted Mercari email, returning a terminal result representing the candidate or
     * failure reason without inferring absent transaction attributes.
     *
     * @param email authenticated external email payload containing plain text or sanitized HTML body
     * @return {@link Parsed} containing immutable candidate values, {@link UnsupportedMessageType}
     *     when the message template is unrecognized, or {@link ParseFailed} when required fields are
     *     missing, malformed, or contradictory
     */
    public ProviderProcessingResult parse(ExternalEmail email) {
        // Step 1: Normalize subject and resolve transaction type
        String subject = normalize(email.subject());
        String type = typeFor(subject);
        String body = normalizeBody(email.plainText(), email.sanitizedHtmlText());
        if (type == null && body != null) {
            type = typeForVariantSubject(subject, body);
        }
        if (type == null) return new UnsupportedMessageType();
        if (body == null) return new ParseFailed();

        // Step 2: Extract mandatory core transaction fields
        Optional<String> transactionId = capture(TRANSACTION_ID, body);
        Optional<String> merchant = capture(MERCHANT, body);
        Optional<BigDecimal> amount = amount(AMOUNT, body);
        Optional<OffsetDateTime> occurredAt = occurredAt(body);
        if (transactionId.isEmpty() || merchant.isEmpty() || amount.isEmpty() || occurredAt.isEmpty()) {
            return new ParseFailed();
        }

        BigDecimal totalAmount = amount.orElseThrow();

        // Step 3: Validate payment funding source evidence (at least one funding label must be present)
        boolean hasPoints = hasLabel(HAS_POINTS, body);
        boolean hasBalance = hasLabel(HAS_BALANCE, body);
        boolean hasCredit = hasLabel(HAS_CREDIT, body);
        if (!hasPoints && !hasBalance && !hasCredit) {
            return new ParseFailed();
        }

        // Step 4: Parse individual funding amounts, defaulting omitted labels to zero
        BigDecimal points = BigDecimal.ZERO;
        if (hasPoints) {
            Optional<BigDecimal> parsedPoints = amount(POINTS, body);
            if (parsedPoints.isEmpty()) return new ParseFailed();
            points = parsedPoints.get();
        }

        BigDecimal balance = BigDecimal.ZERO;
        if (hasBalance) {
            Optional<BigDecimal> parsedBalance = amount(BALANCE, body);
            if (parsedBalance.isEmpty()) return new ParseFailed();
            balance = parsedBalance.get();
        }

        BigDecimal credit = BigDecimal.ZERO;
        if (hasCredit) {
            Optional<BigDecimal> parsedCredit = amount(CREDIT, body);
            if (parsedCredit.isEmpty()) return new ParseFailed();
            credit = parsedCredit.get();
        }

        // Step 5: Construct immutable Parsed candidate with Tokyo timestamp and posting status
        Map<String, BigDecimal> funding = new LinkedHashMap<>();
        funding.put("POINTS", points);
        funding.put("BALANCE", balance);
        funding.put("CREDIT", credit);
        OffsetDateTime timestamp = occurredAt.orElseThrow();
        return new Parsed(
                "MERCARI",
                type,
                transactionId.orElseThrow(),
                totalAmount,
                Currency.getInstance("JPY"),
                timestamp,
                timestamp.toLocalDate(),
                merchant.orElseThrow(),
                null,
                Map.copyOf(funding),
                null,
                "MERCARD_AUTHORIZATION".equals(type) ? "pending" : "posted");
    }

    /** Checks whether a specific funding label exists in the message body. */
    private static boolean hasLabel(Pattern pattern, String body) {
        return pattern.matcher(body).find();
    }

    /** Maps canonical email subjects to their deterministic payment transaction types. */
    private static String typeFor(String subject) {
        return switch (subject) {
            case "iD決済でお支払いがありました" -> "ID_PAYMENT";
            case "Mastercardでお支払いがありました" -> "MASTERCARD_PAYMENT";
            case "コード決済でお支払いがありました" -> "CODE_PAYMENT";
            case "ネット決済でお支払いがありました" -> "ONLINE_PAYMENT";
            case "メルカードのご利用がありました" -> "MERCARD_AUTHORIZATION";
            case "Apple Payでお支払いがありました" -> "APPLE_PAY_PAYMENT";
            default -> null;
        };
    }

    /**
     * Classifies variant payment subjects ending with 'お支払いがありました' by inspecting the explicit payment
     * method stated in the email body against the allowed method registry.
     */
    private static String typeForVariantSubject(String subject, String body) {
        if (!PAYMENT_SUBJECT.matcher(subject).matches()) return null;
        Optional<String> paymentMethod = capture(PAYMENT_METHOD, body);
        if (paymentMethod.isEmpty()) return null;
        return switch (paymentMethod.orElseThrow()) {
            case "iD" -> "ID_PAYMENT";
            case "Mastercard", "Mastercard (バーチャルカード)" -> "MASTERCARD_PAYMENT";
            case "コード決済" -> "CODE_PAYMENT";
            case "ネット決済" -> "ONLINE_PAYMENT";
            case "メルカード" -> "MERCARD_AUTHORIZATION";
            case "Apple Pay" -> "APPLE_PAY_PAYMENT";
            case "Google Pay" -> "GOOGLE_PAY_PAYMENT";
            default -> null;
        };
    }

    /** Normalizes text into Unicode NFKC form with single whitespace separation. */
    private static String normalize(String value) {
        return value == null
                ? ""
                : Normalizer.normalize(value, Normalizer.Form.NFKC).trim().replaceAll("\\s+", " ");
    }

    /** Selects preferred plain-text or sanitized HTML body and converts to Unicode NFKC. */
    private static String normalizeBody(String plainText, String sanitizedHtmlText) {
        String source = plainText != null && !plainText.isBlank() ? plainText : sanitizedHtmlText;
        return source == null ? null : Normalizer.normalize(source, Normalizer.Form.NFKC);
    }

    /**
     * Captures a single named group from the body, ensuring the pattern matches exactly once. If the
     * label occurs multiple times (ambiguous/conflicting values), returns empty to fail closed.
     */
    private static Optional<String> capture(Pattern pattern, String body) {
        Matcher matcher = pattern.matcher(body);
        // Step 1: Find first match
        if (!matcher.find()) return Optional.empty();
        String value = matcher.group(1).trim();
        // Step 2: Uniqueness check - reject if duplicate match occurs
        return matcher.find() ? Optional.empty() : Optional.of(value);
    }

    /** Extracts and validates a monetary JPY amount from the matched pattern group. */
    private static Optional<BigDecimal> amount(Pattern pattern, String body) {
        return capture(pattern, body).flatMap(MercariMessageParser::jpy);
    }

    /** Parses a canonical non-negative integer JPY amount, rejecting leading zeroes. */
    private static Optional<BigDecimal> jpy(String value) {
        if (!value.matches("(?:0|[1-9][0-9]*|[1-9][0-9]{0,2}(?:,[0-9]{3})+)")) return Optional.empty();
        try {
            return Optional.of(new BigDecimal(value.replace(",", "")));
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }

    /**
     * Parses the transaction timestamp in Asia/Tokyo zone, supporting slash dates, kanji dates, and
     * optional seconds. Rejects ambiguous duplicate timestamp labels.
     */
    private static Optional<OffsetDateTime> occurredAt(String body) {
        Matcher matcher = OCCURRED_AT.matcher(body);
        // Step 1: Scan for the first matching occurrence of the timestamp pattern
        if (!matcher.find()) return Optional.empty();

        // Step 2: Extract date and time components
        String yearGroup = matcher.group(1); // Group 1: Year (YYYY)
        String monthGroup = matcher.group(2); // Group 2: Month (MM)
        String dayGroup = matcher.group(3); // Group 3: Day (DD)
        String hourGroup = matcher.group(4); // Group 4: Hour (HH)
        String minuteGroup = matcher.group(5); // Group 5: Minute (mm)
        String secondGroup = matcher.group(6); // Group 6: Optional Seconds (ss)

        // Step 3: Uniqueness check - fail closed if a duplicate timestamp label occurs
        if (matcher.find()) return Optional.empty();

        // Step 4: Construct Tokyo-zoned timestamp (defaulting omitted seconds to 0)
        try {
            int second = secondGroup != null ? Integer.parseInt(secondGroup) : 0;
            return Optional.of(
                    LocalDateTime.of(
                                    Integer.parseInt(yearGroup),
                                    Integer.parseInt(monthGroup),
                                    Integer.parseInt(dayGroup),
                                    Integer.parseInt(hourGroup),
                                    Integer.parseInt(minuteGroup),
                                    second)
                            .atZone(TOKYO)
                            .toOffsetDateTime());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }
}
