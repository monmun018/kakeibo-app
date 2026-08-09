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

/** Strictly converts recognized Mercari notification layouts into immutable import candidates. */
public final class MercariMessageParser {
  private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
  private static final Pattern TRANSACTION_ID = Pattern.compile("(?m)^取引番号\\s*[:：]\\s*(\\S+)\\s*$");
  private static final Pattern AMOUNT = Pattern.compile("(?m)^ご利用金額\\s*[:：]\\s*([0-9,]+)円\\s*$");
  private static final Pattern OCCURRED_AT =
      Pattern.compile(
          "(?m)^ご利用日時\\s*[:：]\\s*(\\d{4})年(\\d{1,2})月(\\d{1,2})日\\s+(\\d{1,2}):(\\d{2})\\s*$");
  private static final Pattern MERCHANT =
      Pattern.compile("(?m)^加盟店\\s*[:：]\\s*(\\S(?:.*\\S)?)\\s*$");
  private static final Pattern POINTS = Pattern.compile("(?m)^ポイント\\s*[:：]\\s*([0-9,]+)円\\s*$");
  private static final Pattern BALANCE = Pattern.compile("(?m)^残高\\s*[:：]\\s*([0-9,]+)円\\s*$");
  private static final Pattern CREDIT = Pattern.compile("(?m)^クレジット\\s*[:：]\\s*([0-9,]+)円\\s*$");

  /**
   * Parses one trusted email, returning a terminal parse result without inferring absent values.
   */
  public ProviderProcessingResult parse(ExternalEmail email) {
    String type = typeFor(normalize(email.subject()));
    if (type == null) return new UnsupportedMessageType();
    String body = normalizeBody(email.plainText(), email.sanitizedHtmlText());
    if (body == null || !requiredLabelsOccurExactlyOnce(body)) return new ParseFailed();

    Optional<String> transactionId = capture(TRANSACTION_ID, body);
    Optional<String> merchant = capture(MERCHANT, body);
    Optional<BigDecimal> amount = amount(AMOUNT, body);
    Optional<OffsetDateTime> occurredAt = occurredAt(body);
    Optional<BigDecimal> points = amount(POINTS, body);
    Optional<BigDecimal> balance = amount(BALANCE, body);
    Optional<BigDecimal> credit = amount(CREDIT, body);
    if (transactionId.isEmpty()
        || merchant.isEmpty()
        || amount.isEmpty()
        || occurredAt.isEmpty()
        || points.isEmpty()
        || balance.isEmpty()
        || credit.isEmpty()) return new ParseFailed();

    Map<String, BigDecimal> funding = new LinkedHashMap<>();
    funding.put("POINTS", points.orElseThrow());
    funding.put("BALANCE", balance.orElseThrow());
    funding.put("CREDIT", credit.orElseThrow());
    OffsetDateTime timestamp = occurredAt.orElseThrow();
    return new Parsed(
        "MERCARI",
        type,
        transactionId.orElseThrow(),
        amount.orElseThrow(),
        Currency.getInstance("JPY"),
        timestamp,
        timestamp.toLocalDate(),
        merchant.orElseThrow(),
        null,
        Map.copyOf(funding),
        null,
        "MERCARD_AUTHORIZATION".equals(type) ? "pending" : "posted");
  }

  private static String typeFor(String subject) {
    return switch (subject) {
      case "iD決済でお支払いがありました" -> "ID_PAYMENT";
      case "Mastercardでお支払いがありました" -> "MASTERCARD_PAYMENT";
      case "コード決済でお支払いがありました" -> "CODE_PAYMENT";
      case "ネット決済でお支払いがありました" -> "ONLINE_PAYMENT";
      case "メルカードのご利用がありました" -> "MERCARD_AUTHORIZATION";
      default -> null;
    };
  }

  private static String normalize(String value) {
    return value == null
        ? ""
        : Normalizer.normalize(value, Normalizer.Form.NFKC).trim().replaceAll("\\s+", " ");
  }

  private static String normalizeBody(String plainText, String sanitizedHtmlText) {
    String source = plainText != null && !plainText.isBlank() ? plainText : sanitizedHtmlText;
    return source == null ? null : Normalizer.normalize(source, Normalizer.Form.NFKC);
  }

  private static Optional<String> capture(Pattern pattern, String body) {
    Matcher matcher = pattern.matcher(body);
    if (!matcher.find()) return Optional.empty();
    String value = matcher.group(1).trim();
    return matcher.find() ? Optional.empty() : Optional.of(value);
  }

  private static Optional<BigDecimal> amount(Pattern pattern, String body) {
    return capture(pattern, body).flatMap(MercariMessageParser::jpy);
  }

  private static Optional<BigDecimal> jpy(String value) {
    if (!value.matches("(?:0|[1-9][0-9]*|[1-9][0-9]{0,2}(?:,[0-9]{3})+)")) return Optional.empty();
    try {
      return Optional.of(new BigDecimal(value.replace(",", "")));
    } catch (NumberFormatException exception) {
      return Optional.empty();
    }
  }

  private static Optional<OffsetDateTime> occurredAt(String body) {
    Matcher matcher = OCCURRED_AT.matcher(body);
    if (!matcher.find()) return Optional.empty();
    try {
      return Optional.of(
          LocalDateTime.of(
                  Integer.parseInt(matcher.group(1)),
                  Integer.parseInt(matcher.group(2)),
                  Integer.parseInt(matcher.group(3)),
                  Integer.parseInt(matcher.group(4)),
                  Integer.parseInt(matcher.group(5)))
              .atZone(TOKYO)
              .toOffsetDateTime());
    } catch (RuntimeException exception) {
      return Optional.empty();
    }
  }

  /**
   * Requires each contractual label once so a message cannot silently select one conflicting row.
   */
  private static boolean requiredLabelsOccurExactlyOnce(String body) {
    return java.util.stream.Stream.of("取引番号", "加盟店", "ご利用金額", "ご利用日時", "ポイント", "残高", "クレジット")
        .allMatch(label -> labelCount(body, label) == 1);
  }

  private static long labelCount(String body, String label) {
    Pattern pattern = Pattern.compile("(?m)^" + Pattern.quote(label) + "\\s*[:：]");
    return pattern.matcher(body).results().count();
  }
}
