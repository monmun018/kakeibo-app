package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class MailImportVerificationRedirectPolicyTest {

    private final MailImportVerificationRedirectPolicy policy =
            new MailImportVerificationRedirectPolicy(
                    List.of("mail.google.com", "mail-settings.google.com", "accounts.google.com"));

    @ParameterizedTest(name = "{0}")
    @MethodSource("locations")
    void appliesTheConfiguredRedirectPolicyConsistently(String location, boolean allowed) {
        assertThat(policy.allows(URI.create(location))).isEqualTo(allowed);
    }

    private static java.util.stream.Stream<Arguments> locations() {
        return java.util.stream.Stream.of(
                Arguments.of(
                        "https://mail-settings.google.com/mail/vf-%5BANGjdJ92WClfuqyjkkslgHn_Nfs7QQIgcvq8vkteZ3GtAUGz3bFt12kJcuV8V5OxJVmmANNpZRj0zQBcufj1x18XSAzmjMgAfybgJgRuLtA28oe7Dd-lbPut6zpadiM%5D-wRS4EkQA8PUoxVVA_98XC4e7IB8",
                        true),
                Arguments.of("https://mail.google.com/mail/vf-sample-token", true),
                Arguments.of("https://mail.google.com/verification", true),
                Arguments.of("https://mail-settings.google.com:443/mail/vf-sample-token", true),
                Arguments.of("http://mail.google.com/mail/vf-sample-token", false),
                Arguments.of("https://user@mail.google.com/mail/vf-sample-token", false),
                Arguments.of("https://mail.google.com:8080/mail/vf-sample-token", false),
                Arguments.of("https://evil.example/mail/vf-sample-token", false));
    }
}
