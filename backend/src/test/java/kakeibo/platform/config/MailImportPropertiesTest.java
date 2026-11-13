package kakeibo.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MailImportPropertiesTest {

    @Test
    void isDisabledByDefaultUntilExplicitlyEnabled() {
        MailImportProperties properties = new MailImportProperties();

        assertThat(properties.isEnabled()).isFalse();
    }

    @Test
    void enabledConfigurationRequiresMailboxAndOauthSecrets() {
        MailImportProperties properties = new MailImportProperties();
        properties.setEnabled(true);

        assertThatThrownBy(properties::validateEnabledConfiguration)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void enabledConfigurationRejectsNonHostVerificationAllowlistEntries() {
        MailImportProperties properties = configuredProperties();
        properties.setVerificationAllowedHosts(java.util.List.of("https://mail.google.com"));

        assertThatThrownBy(properties::validateEnabledConfiguration)
                .isInstanceOf(IllegalStateException.class);
    }

    private MailImportProperties configuredProperties() {
        MailImportProperties properties = new MailImportProperties();
        properties.setEnabled(true);
        properties.setMailboxAddress("mailbox@example.com");
        properties.setOauthClientId("client-id");
        properties.setOauthClientSecret("client-secret");
        properties.setOauthRefreshToken("refresh-token");
        properties.setVerificationAllowedHosts(java.util.List.of("mail.google.com"));
        return properties;
    }
}
