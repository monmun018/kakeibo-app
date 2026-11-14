package kakeibo.contexts.receipt.infrastructure.llm;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.WarningResult;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParsedReceiptResult;
import kakeibo.sharedkernel.application.UnprocessableException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Provides a deterministic parser fallback when no external language model is configured. */
@Component
@RequiredArgsConstructor
public class HeuristicReceiptTextParser implements ReceiptTextParser {

    private static final Pattern DATE_ISO =
            Pattern.compile("\\b(20\\d{2})[-/年](\\d{1,2})[-/月](\\d{1,2})日?\\b");
    private static final Pattern MONEY_PATTERN =
            Pattern.compile(
                    "(?<![\\d,])([¥￥$₫])?\\s*((?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d{1,2})?)(?![\\d,])");
    private static final Pattern POINT_OR_UNIT_SUFFIX =
            Pattern.compile("^\\s*(?:[pP]|pt|PT|ポイント|ﾎﾟｲﾝﾄ|点|個|枚|人|本|冊|杯|皿|台|着|足|件|回|折|袋|箱|パック|缶|通)\\b");
    private static final List<String> TENDER_OR_CHANGE_KEYWORDS =
            List.of("お預り", "お預かり", "預り", "預かり", "現預", "受取", "お釣", "おつり", "釣銭", "釣り", "返金");
    private static final List<String> POINT_BALANCE_KEYWORDS =
            List.of(
                    "ポイント残高", "ﾎﾟｲﾝﾄ残高", "累計ポイント", "累計ﾎﾟｲﾝﾄ", "獲得ポイント", "今回ポイント", "ポイント利用", "ポイント対象",
                    "有功ポイント", "ポイント合計");

    private final ObjectMapper objectMapper;

    @Override
    public ParsedReceiptResult parse(String rawText, BigDecimal ocrConfidenceScore) {
        if (rawText == null || rawText.isBlank()) {
            throw new UnprocessableException("OCR text is empty");
        }

        String merchant = detectMerchant(rawText);
        LocalDate purchasedAt = detectDate(rawText);
        BigDecimal total = detectTotal(rawText);
        BigDecimal tax = detectByKeyword(rawText, List.of("tax", "消費税", "税"));
        BigDecimal subtotal = detectByKeyword(rawText, List.of("subtotal", "小計"));
        if (subtotal == null && total != null && tax != null) {
            subtotal = total.subtract(tax);
        }
        String currency = detectCurrency(rawText);

        List<WarningResult> warnings = new java.util.ArrayList<>();
        if (total == null) {
            warnings.add(
                    new WarningResult("TOTAL_NOT_FOUND", "Could not detect total amount confidently"));
        }
        if (purchasedAt == null) {
            warnings.add(
                    new WarningResult("DATE_NOT_FOUND", "Could not detect purchase date confidently"));
        }

        BigDecimal confidence =
                calculateConfidence(merchant, purchasedAt, total, warnings, ocrConfidenceScore);
        Map<String, Object> parsed = new LinkedHashMap<>();
        parsed.put("merchantName", merchant);
        parsed.put("purchasedAt", purchasedAt != null ? purchasedAt.toString() : null);
        parsed.put("currency", currency);
        parsed.put("subtotal", subtotal);
        parsed.put("tax", tax);
        parsed.put("total", total);
        parsed.put("items", List.of());
        parsed.put("warnings", warnings);
        parsed.put("confidenceScore", confidence);

        String parsedJson = writeJson(parsed);
        return new ParsedReceiptResult(
                parsedJson,
                parsedJson,
                merchant,
                purchasedAt,
                currency,
                subtotal,
                tax,
                total,
                List.of(),
                warnings,
                confidence);
    }

    @Override
    public ParserAuditMetadata auditMetadata() {
        return new ParserAuditMetadata("heuristic", "heuristic-rules", "rules-v1");
    }

    private String detectMerchant(String text) {
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.length() < 2) {
                continue;
            }
            return trimmed.length() > 160 ? trimmed.substring(0, 160) : trimmed;
        }
        return null;
    }

    private LocalDate detectDate(String text) {
        Matcher m = DATE_ISO.matcher(text);
        if (m.find()) {
            try {
                return LocalDate.of(
                        Integer.parseInt(m.group(1)),
                        Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)));
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * Prefers totals on semantic keyword lines before falling back to payment methods or candidate
     * amounts.
     */
    private BigDecimal detectTotal(String text) {
        // Step 1: Look for explicit total keywords
        BigDecimal totalByKeyword =
                detectByKeyword(
                        text,
                        List.of(
                                "合計", "合言十", "お買上計", "お買い上げ計", "請求額", "領収額", "お支払計", "支払総額", "総計", "総合計", "total"),
                        true);
        if (totalByKeyword != null) {
            return totalByKeyword;
        }

        // Step 2: Fall back to payment methods when total line is distorted or missing
        BigDecimal paymentByKeyword =
                detectByKeyword(
                        text, List.of("支払", "決済", "id支払", "現計", "電子マ", "クレジット", "売上", "キャッシュレス"), false);
        if (paymentByKeyword != null) {
            return paymentByKeyword;
        }

        // Step 3: Candidate fallback: return null to trigger TOTAL_NOT_FOUND warning
        // rather than guessing an arbitrary number or loyalty point balance.
        return null;
    }

    private BigDecimal detectByKeyword(String text, List<String> keywords) {
        return detectByKeyword(text, keywords, false);
    }

    private BigDecimal detectByKeyword(String text, List<String> keywords, boolean isTotalSearch) {
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String normalizedLine = line.replaceAll("[\\s　]+", "");
            String lower = normalizedLine.toLowerCase(Locale.ROOT);

            // Check if line represents customer tender or change given
            if (TENDER_OR_CHANGE_KEYWORDS.stream().anyMatch(normalizedLine::contains)) {
                continue;
            }

            // Check if line represents loyalty point balance or accumulation
            if (POINT_BALANCE_KEYWORDS.stream().anyMatch(normalizedLine::contains)) {
                continue;
            }

            if (keywords.stream().noneMatch(k -> lower.contains(k.toLowerCase(Locale.ROOT)))) {
                continue;
            }

            boolean hasCurrency =
                    line.contains("¥")
                            || line.contains("￥")
                            || line.contains("$")
                            || line.contains("₫")
                            || line.contains("円");
            boolean isPointLine =
                    lower.contains("ポイント")
                            || lower.contains("ﾎﾟｲﾝﾄ")
                            || lower.contains("point")
                            || lower.contains("术外")
                            || lower.contains("ﾎﾟｲﾄ");

            Matcher m = MONEY_PATTERN.matcher(line);
            BigDecimal last = null;
            while (m.find()) {
                int end = m.end();
                String remainder = line.substring(end);
                if (POINT_OR_UNIT_SUFFIX.matcher(remainder).find()) {
                    continue;
                }

                String currencySymbol = m.group(1); // Group 1: Currency prefix (¥, ￥, $, ₫)
                String amountText = m.group(2); // Group 2: Amount digits
                if (isPointLine && currencySymbol == null && !line.contains("円")) {
                    continue;
                }

                BigDecimal value = parseMoney(amountText);
                if (value != null) {
                    last = value;
                }
            }
            if (last != null) {
                return last;
            }
        }
        return null;
    }

    private BigDecimal parseMoney(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(raw.replace(",", "")).setScale(2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String detectCurrency(String text) {
        if (text.contains("¥") || text.contains("￥") || text.contains("JPY")) {
            return "JPY";
        }
        if (text.contains("$") || text.contains("USD")) {
            return "USD";
        }
        if (text.contains("VND") || text.contains("₫")) {
            return "VND";
        }
        return null;
    }

    /** Scores completeness conservatively and caps heuristic confidence below full certainty. */
    private BigDecimal calculateConfidence(
            String merchant,
            LocalDate purchasedAt,
            BigDecimal total,
            List<WarningResult> warnings,
            BigDecimal ocrConfidenceScore) {
        BigDecimal score = new BigDecimal("0.40");
        if (merchant != null && !merchant.isBlank()) {
            score = score.add(new BigDecimal("0.20"));
        }
        if (purchasedAt != null) {
            score = score.add(new BigDecimal("0.20"));
        }
        if (total != null) {
            score = score.add(new BigDecimal("0.20"));
        }
        if (!warnings.isEmpty()) {
            score =
                    score.subtract(
                            new BigDecimal("0.10")
                                    .min(new BigDecimal("0.05").multiply(BigDecimal.valueOf(warnings.size()))));
        }
        if (ocrConfidenceScore != null) {
            score =
                    score
                            .add(ocrConfidenceScore.min(BigDecimal.ONE).max(BigDecimal.ZERO))
                            .divide(new BigDecimal("2"), 4, RoundingMode.HALF_UP);
        }
        if (score.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }
        if (score.compareTo(BigDecimal.ONE) > 0) {
            return BigDecimal.ONE;
        }
        return score.setScale(4, RoundingMode.HALF_UP);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize parse payload", ex);
        }
    }
}
