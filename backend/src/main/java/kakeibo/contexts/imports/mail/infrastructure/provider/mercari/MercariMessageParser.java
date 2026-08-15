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
   * Parses one trusted email, returning a terminal parse result without inferring absent values.
   */
  public ProviderProcessingResult parse(ExternalEmail email) {
    String subject = normalize(email.subject());
    String type = typeFor(subject);
    String body = normalizeBody(email.plainText(), email.sanitizedHtmlText());
    if (type == null && body != null) type = typeForVariantSubject(subject, body);
    if (type == null) return new UnsupportedMessageType();
    if (body == null) return new ParseFailed();

    Optional<String> transactionId = capture(TRANSACTION_ID, body);
    Optional<String> merchant = capture(MERCHANT, body);
    Optional<BigDecimal> amount = amount(AMOUNT, body);
    Optional<OffsetDateTime> occurredAt = occurredAt(body);
    if (transactionId.isEmpty() || merchant.isEmpty() || amount.isEmpty() || occurredAt.isEmpty())
      return new ParseFailed();

    BigDecimal totalAmount = amount.orElseThrow();

    boolean hasPoints = hasLabel(HAS_POINTS, body);
    boolean hasBalance = hasLabel(HAS_BALANCE, body);
    boolean hasCredit = hasLabel(HAS_CREDIT, body);
    if (!hasPoints && !hasBalance && !hasCredit) return new ParseFailed();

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

  private static boolean hasLabel(Pattern pattern, String body) {
    return pattern.matcher(body).find();
  }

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
    String group1 = matcher.group(1);
    String group2 = matcher.group(2);
    String group3 = matcher.group(3);
    String group4 = matcher.group(4);
    String group5 = matcher.group(5);
    String group6 = matcher.group(6);
    if (matcher.find()) return Optional.empty();
    try {
      int second = group6 != null ? Integer.parseInt(group6) : 0;
      return Optional.of(
          LocalDateTime.of(
                  Integer.parseInt(group1),
                  Integer.parseInt(group2),
                  Integer.parseInt(group3),
                  Integer.parseInt(group4),
                  Integer.parseInt(group5),
                  second)
              .atZone(TOKYO)
              .toOffsetDateTime());
    } catch (RuntimeException exception) {
      return Optional.empty();
    }
  }
}
