package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class GmailMimeFixtureContractTest {

    @Test
    void fixtureContainsNoOauthTokenOrVerificationUrl() throws IOException {
        String fixture = load("mail-import/gmail/forwarded-id.eml");

        assertThat(fixture).doesNotContain("ya29.").doesNotContain("accounts.google.com");
    }

    private String load(String resourcePath) throws IOException {
        try (InputStream inputStream =
                GmailMimeFixtureContractTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
