package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class MailImportVerificationRedirectPolicyTest {

  private final MailImportVerificationRedirectPolicy policy =
      new MailImportVerificationRedirectPolicy(List.of("mail.google.com", "accounts.google.com"));

  @ParameterizedTest(name = "{0}")
  @MethodSource("locations")
  void appliesTheConfiguredRedirectPolicyConsistently(String location, boolean allowed) {
    assertThat(policy.allows(URI.create(location))).isEqualTo(allowed);
  }

  private static java.util.stream.Stream<Arguments> locations() {
    return java.util.stream.Stream.of(
        Arguments.of("https://mail.google.com/mail/u/0/?hl=en&foo=bar#settings/fwdandpop", true),
        Arguments.of("https://accounts.google.com/verification?service=mail", true),
        Arguments.of("http://mail.google.com/verification", false),
        Arguments.of("https://user@mail.google.com/verification", false),
        Arguments.of("https://mail.google.com:443/verification", false),
        Arguments.of("https://mail.google.com/%76erification", false),
        Arguments.of("https://mail.google.com/verification?%63ontinue=https://evil.example", false),
        Arguments.of("https://mail.google.com/verification?next=https://evil.example", false));
  }
}
