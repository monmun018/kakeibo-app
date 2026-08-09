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
}
