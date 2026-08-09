package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort;
import kakeibo.contexts.imports.mail.application.port.MailImportRunCreationStore;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

class MailImportRunServiceIntegrationTest {
  @Test
  void springCreatesRunServiceUsingItsProductionConstructor() {
    try (var context = new AnnotationConfigApplicationContext(RunServiceConfiguration.class)) {
      assertThat(context.getBean(MailImportRunService.class)).isNotNull();
    }
  }

  @Test
  void doubleClickReusesActiveRunWithoutASecondOutboxEvent() {
    MailImportRunCreationStore store = mock(MailImportRunCreationStore.class);
    MailImportOutboxPort outbox = mock(MailImportOutboxPort.class);
    UUID userId = UUID.randomUUID();
    UUID runId = UUID.randomUUID();
    when(store.findActiveRunId(userId)).thenReturn(java.util.Optional.of(runId));
    MailImportRunService service =
        new MailImportRunService(store, outbox, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

    MailImportRunService.CreateRunResult result =
        service.createOrReuseRun(userId, MailImportRange.TWO_WEEKS);

    assertThat(result.runId()).isEqualTo(runId);
    assertThat(result.reused()).isTrue();
    verifyNoInteractions(outbox);
  }

  @Test
  void createsRunsOnlyAfterTheConnectionStoreAcceptsTheSetupState() {
    MailImportRunCreationStore store = mock(MailImportRunCreationStore.class);
    MailImportOutboxPort outbox = mock(MailImportOutboxPort.class);
    UUID userId = UUID.randomUUID();
    when(store.findActiveRunId(userId)).thenReturn(java.util.Optional.empty());
    when(store.createQueuedRun(
            userId,
            MailImportRange.TWO_WEEKS,
            java.time.OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC)))
        .thenThrow(new MailImportConnectionNotReadyException());
    MailImportRunService service =
        new MailImportRunService(store, outbox, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> service.createOrReuseRun(userId, MailImportRange.TWO_WEEKS))
        .isInstanceOf(MailImportConnectionNotReadyException.class);
    verifyNoInteractions(outbox);
  }

  @Configuration(proxyBeanMethods = false)
  @ComponentScan(
      basePackageClasses = MailImportRunService.class,
      useDefaultFilters = false,
      includeFilters =
          @ComponentScan.Filter(
              type = FilterType.ASSIGNABLE_TYPE,
              classes = MailImportRunService.class))
  static class RunServiceConfiguration {
    @Bean
    Clock clock() {
      return Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
    }

    @Bean
    MailImportRunCreationStore store() {
      return mock(MailImportRunCreationStore.class);
    }

    @Bean
    MailImportOutboxPort outbox() {
      return mock(MailImportOutboxPort.class);
    }
  }
}
