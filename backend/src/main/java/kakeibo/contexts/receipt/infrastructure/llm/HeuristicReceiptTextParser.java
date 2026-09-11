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
          "([¥￥$₫])?\\s*([0-9]{1,3}(?:,[0-9]{3})*(?:\\.\\d{1,2})?|[0-9]+(?:\\.\\d{1,2})?)");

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

  /** Prefers totals on semantic keyword lines before falling back to the largest amount. */
  private BigDecimal detectTotal(String text) {
    // Step 1: Look for explicit total keywords
    BigDecimal totalByKeyword = detectByKeyword(text, List.of("total", "合計", "お買上計", "請求額"));
    if (totalByKeyword != null) {
      return totalByKeyword;
    }

    // Step 2: Fall back to payment methods when total line is distorted or missing
    BigDecimal paymentByKeyword = detectByKeyword(text, List.of("支払", "決済", "id支払", "現計", "電子マ"));
    if (paymentByKeyword != null) {
      return paymentByKeyword;
    }

    // Step 3: Fall back to highest monetary amount
    Matcher matcher = MONEY_PATTERN.matcher(text);
    BigDecimal max = null;
    while (matcher.find()) {
      int end = matcher.end();
      if (end < text.length()) {
        char next = text.charAt(end);
        if (next == 'P' || next == 'p' || next == '点' || next == '個' || next == '枚') {
          continue;
        }
      }
      BigDecimal value = parseMoney(matcher.group(2));
      if (value == null) {
        continue;
      }
      if (max == null || value.compareTo(max) > 0) {
        max = value;
      }
    }
    return max;
  }

  private BigDecimal detectByKeyword(String text, List<String> keywords) {
    String[] lines = text.split("\\r?\\n");
    for (String line : lines) {
      String lower = line.toLowerCase(Locale.ROOT);
      if (keywords.stream().noneMatch(lower::contains)) {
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
      if (isPointLine && !hasCurrency) {
        continue;
      }

      Matcher m = MONEY_PATTERN.matcher(line);
      BigDecimal last = null;
      while (m.find()) {
        int end = m.end();
        if (end < line.length()) {
          char next = line.charAt(end);
          if (next == 'P' || next == 'p' || next == '点' || next == '個' || next == '枚') {
            continue;
          }
        }
        BigDecimal value = parseMoney(m.group(2));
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
