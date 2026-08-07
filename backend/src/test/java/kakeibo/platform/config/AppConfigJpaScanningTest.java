package kakeibo.platform.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

class AppConfigJpaScanningTest {

  @Test
  void scansPlatformOutboxJpaTypes() {
    assertThat(AppConfig.class.getAnnotation(EntityScan.class).basePackages())
        .contains("kakeibo.platform.messaging.outbox");
    assertThat(AppConfig.class.getAnnotation(EnableJpaRepositories.class).basePackages())
        .contains("kakeibo.platform.messaging.outbox");
  }
}
