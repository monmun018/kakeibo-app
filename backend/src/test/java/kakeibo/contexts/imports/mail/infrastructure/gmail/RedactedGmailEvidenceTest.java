package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class RedactedGmailEvidenceTest {

    @Test
    void redactsMessageIdentifierAndRestrictsHeadersAndRedirectToSafeValues() {
        RedactedGmailEvidence evidence =
                RedactedGmailEvidence.record(
                        "verification",
                        GateStatus.PASS,
                        "real-message-id@example.test",
                        List.of(" delivered-to ", "Authentication-Results", "Authorization", "X-Trace"),
                        "Mercari.JP",
                        true,
                        true,
                        "https://accounts.google.com/o/oauth2/v2/auth?token=not-safe",
                        List.of());

        assertThat(evidence.messageIdHash())
                .isEqualTo("29cdb941747fb35e616cb119d22acf8febfcdd025e601e01d6606c4da1e45b2c");
        assertThat(evidence.headerNames()).containsExactly("authentication-results", "delivered-to");
        assertThat(evidence.dkimDomain()).isEqualTo("mercari.jp");
        assertThat(evidence.redirectHost()).isEqualTo("accounts.google.com");
    }
}
