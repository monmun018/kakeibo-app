package kakeibo.contexts.imports.mail.infrastructure.provider.mercari;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.List;
import java.util.stream.Stream;
import kakeibo.contexts.imports.mail.application.port.AuthenticityFailed;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.contexts.imports.mail.application.port.ParseFailed;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.UnsupportedMessageType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class MercariProviderAdapterTest {

  private final MercariProviderAdapter provider = new MercariProviderAdapter();

  @ParameterizedTest
  @MethodSource("supportedFixtures")
  void parsesTrustedNotificationIntoItsExactCandidateValues(
      String fixture,
      String subject,
      String type,
      String transactionId,
      String amount,
      String postingStatus) {
    Parsed parsed = (Parsed) provider.process(email(subject, fixture));

    assertThat(parsed.provider()).isEqualTo("MERCARI");
    assertThat(parsed.providerMessageType()).isEqualTo(type);
    assertThat(parsed.providerTransactionId()).isEqualTo(transactionId);
    assertThat(parsed.amount()).isEqualByComparingTo(amount);
    assertThat(parsed.currency()).isEqualTo(Currency.getInstance("JPY"));
    assertThat(parsed.occurredAt()).isEqualTo(OffsetDateTime.parse("2026-08-09T10:15:00+09:00"));
    assertThat(parsed.transactionDate()).hasToString("2026-08-09");
    assertThat(parsed.merchant()).isEqualTo("Example Store");
    assertThat(parsed.fundingBreakdown())
        .containsEntry("POINTS", new BigDecimal("100"))
        .containsEntry("BALANCE", new BigDecimal("200"))
        .containsEntry("CREDIT", new BigDecimal("700"));
    assertThat(parsed.postingStatus()).isEqualTo(postingStatus);
  }

  static Stream<org.junit.jupiter.params.provider.Arguments> supportedFixtures() {
    return Stream.of(
        org.junit.jupiter.params.provider.Arguments.of(
            "id-payment", "iD決済でお支払いがありました", "ID_PAYMENT", "ID-1001", "1000", "posted"),
        org.junit.jupiter.params.provider.Arguments.of(
            "mastercard-payment",
            "Mastercardでお支払いがありました",
            "MASTERCARD_PAYMENT",
            "MC-1002",
            "1000",
            "posted"),
        org.junit.jupiter.params.provider.Arguments.of(
            "code-payment", "コード決済でお支払いがありました", "CODE_PAYMENT", "CODE-1003", "1000", "posted"),
        org.junit.jupiter.params.provider.Arguments.of(
            "online-payment",
            "ネット決済でお支払いがありました",
            "ONLINE_PAYMENT",
            "ONLINE-1004",
            "1000",
            "posted"),
        org.junit.jupiter.params.provider.Arguments.of(
            "mercard-authorization",
            "メルカードのご利用がありました",
            "MERCARD_AUTHORIZATION",
            "MERCARD-1005",
            "1000",
            "pending"));
  }

  @Test
  void acceptsNoReplySenderAddress() {
    ExternalEmail trusted =
        new ExternalEmail(
            "synthetic-message",
            OffsetDateTime.parse("2026-08-09T10:15:00+09:00"),
            List.of("import@example.test"),
            new HeaderAuthenticationEvidence(
                "no-reply@mercari.jp", List.of(), "mercari.jp", true, true, true, false),
            "synthetic-fingerprint",
            "Mastercardでお支払いがありました",
            "取引番号: MC-999\nご利用金額: 5,000円\nご利用日時: 2026年8月9日 10:15\n加盟店: Real Store\nポイント: 0円\n残高: 5,000円\nクレジット: 0円\n",
            null);

    assertThat(provider.process(trusted)).isInstanceOf(Parsed.class);
  }

  @Test
  void rejectsUntrustedMessageBeforeItsMalformedBodyCanBeParsed() {
    ExternalEmail untrusted =
        new ExternalEmail(
            "synthetic-message",
            OffsetDateTime.parse("2026-08-09T10:15:00+09:00"),
            List.of("import@example.test"),
            new HeaderAuthenticationEvidence(
                "notice@mercari.jp", List.of(), "mercari.jp", false, true, true, false),
            "synthetic-fingerprint",
            "iD決済でお支払いがありました",
            "not parseable",
            null);

    assertThat(provider.process(untrusted)).isInstanceOf(AuthenticityFailed.class);
  }

  @Test
  void rejectsSpfAndArcAsSubstitutesForRequiredDkimAndDmarcEvidence() {
    ExternalEmail misleading =
        new ExternalEmail(
            "synthetic-message",
            OffsetDateTime.parse("2026-08-09T10:15:00+09:00"),
            List.of("import@example.test"),
            new HeaderAuthenticationEvidence(
                "notice@mercari.jp",
                List.of("Received-SPF", "ARC-Seal"),
                "mercari.jp",
                false,
                false,
                false,
                false),
            "synthetic-fingerprint",
            "iD決済でお支払いがありました",
            "not parseable",
            null);

    assertThat(provider.process(misleading)).isInstanceOf(AuthenticityFailed.class);
  }

  @Test
  void rejectsUnknownTrustedSubjectsWithoutGuessingTheirType() {
    assertThat(provider.process(email("お知らせ", "id-payment")))
        .isInstanceOf(UnsupportedMessageType.class);
  }

  @Test
  void rejectsSupportedSubjectWhenAnyRequiredFundingLabelIsMissing() {
    assertThat(provider.process(email("iD決済でお支払いがありました", "missing-credit")))
        .isInstanceOf(ParseFailed.class);
  }

  @ParameterizedTest
  @MethodSource("duplicateRequiredLabels")
  void rejectsRepeatedRequiredLabelsInsteadOfUsingTheFirstValue(String repeatedLabel) {
    String body = fixture("id-payment") + "\n" + repeatedLabel;

    assertThat(provider.process(emailWithBody("iD決済でお支払いがありました", body)))
        .isInstanceOf(ParseFailed.class);
  }

  static Stream<Arguments> duplicateRequiredLabels() {
    return Stream.of(
        Arguments.of("取引番号: ID-OTHER"),
        Arguments.of("加盟店: Other Store"),
        Arguments.of("ご利用金額: 2,000円"),
        Arguments.of("ご利用日時: 2026年8月10日 10:15"),
        Arguments.of("ポイント: 101円"),
        Arguments.of("残高: 201円"),
        Arguments.of("クレジット: 701円"));
  }

  @ParameterizedTest
  @MethodSource("invalidJpyAmounts")
  void rejectsMalformedJpyAmountInsteadOfSilentlyNormalizingIt(String amount) {
    String body = fixture("id-payment").replace("1,000円", amount + "円");

    assertThat(provider.process(emailWithBody("iD決済でお支払いがありました", body)))
        .isInstanceOf(ParseFailed.class);
  }

  static Stream<Arguments> invalidJpyAmounts() {
    return Stream.of(
        Arguments.of("1,,000"),
        Arguments.of("10,00"),
        Arguments.of("+1000"),
        Arguments.of("1000.00"));
  }

  @ParameterizedTest
  @MethodSource("leadingZeroJpyFields")
  void rejectsLeadingZeroAmountsForPaymentAndFundingLabels(
      String label, String canonicalValue, String leadingZeroValue) {
    String body =
        fixture("id-payment")
            .replace(label + ": " + canonicalValue + "円", label + ": " + leadingZeroValue + "円");

    assertThat(provider.process(emailWithBody("iD決済でお支払いがありました", body)))
        .isInstanceOf(ParseFailed.class);
  }

  static Stream<Arguments> leadingZeroJpyFields() {
    return Stream.of(
        Arguments.of("ご利用金額", "1,000", "00"),
        Arguments.of("ポイント", "100", "01"),
        Arguments.of("残高", "200", "0001"),
        Arguments.of("クレジット", "700", "01"));
  }

  @ParameterizedTest
  @MethodSource("canonicalJpyAmounts")
  void acceptsCanonicalUngroupedAndGroupedJpyAmounts(String amount) {
    String body = fixture("id-payment").replace("1,000円", amount + "円");

    assertThat(provider.process(emailWithBody("iD決済でお支払いがありました", body))).isInstanceOf(Parsed.class);
  }

  static Stream<Arguments> canonicalJpyAmounts() {
    return Stream.of(Arguments.of("0"), Arguments.of("1000"), Arguments.of("1,000"));
  }

  private ExternalEmail email(String subject, String fixture) {
    return emailWithBody(subject, fixture(fixture));
  }

  private ExternalEmail emailWithBody(String subject, String body) {
    return new ExternalEmail(
        "synthetic-message",
        OffsetDateTime.parse("2026-08-09T10:15:00+09:00"),
        List.of("import@example.test"),
        new HeaderAuthenticationEvidence(
            "notice@mercari.jp",
            List.of("Authentication-Results"),
            "mercari.jp",
            true,
            true,
            true,
            false),
        "synthetic-fingerprint",
        subject,
        body,
        null);
  }

  private String fixture(String name) {
    try {
      return Files.readString(
          Path.of("src/test/resources/mail-import/mercari/" + name + ".eml"),
          StandardCharsets.UTF_8);
    } catch (IOException exception) {
      throw new AssertionError("synthetic fixture is unavailable", exception);
    }
  }
}
