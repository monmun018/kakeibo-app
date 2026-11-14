package kakeibo.contexts.imports.mail.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

class MailRunCommandServiceIntegrationTest {
    @Test
    void springCreatesRunServiceUsingItsProductionConstructor() {
        try (var context = new AnnotationConfigApplicationContext(RunServiceConfiguration.class)) {
            assertThat(context.getBean(MailRunCommandService.class)).isNotNull();
        }
    }

    @Test
    void doubleClickReusesActiveRunWithoutASecondOutboxEvent() {
        MailRunRepository store = mock(MailRunRepository.class);
        MailImportOutboxPort outbox = mock(MailImportOutboxPort.class);
        UUID userId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();
        when(store.findActiveRunId(userId)).thenReturn(Optional.of(runId));
        MailRunCommandService service =
                new MailRunCommandService(store, outbox, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

        MailRunCommandService.CreateRunResult result =
                service.createOrReuseRun(userId, MailImportRange.TWO_WEEKS);

        assertThat(result.runId()).isEqualTo(runId);
        assertThat(result.reused()).isTrue();
        verifyNoInteractions(outbox);
    }

    @Test
    void createsRunsOnlyAfterTheConnectionStoreAcceptsTheSetupState() {
        MailRunRepository store = mock(MailRunRepository.class);
        MailImportOutboxPort outbox = mock(MailImportOutboxPort.class);
        UUID userId = UUID.randomUUID();
        when(store.findActiveRunId(userId)).thenReturn(Optional.empty());
        when(store.createQueuedRun(
                        userId,
                        MailImportRange.TWO_WEEKS,
                        OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC)))
                .thenThrow(new MailImportConnectionNotReadyException());
        MailRunCommandService service =
                new MailRunCommandService(store, outbox, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

        Assertions.assertThatThrownBy(
                        () -> service.createOrReuseRun(userId, MailImportRange.TWO_WEEKS))
                .isInstanceOf(MailImportConnectionNotReadyException.class);
        verifyNoInteractions(outbox);
    }

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(
            basePackageClasses = MailRunCommandService.class,
            useDefaultFilters = false,
            includeFilters =
                    @ComponentScan.Filter(
                            type = FilterType.ASSIGNABLE_TYPE,
                            classes = MailRunCommandService.class))
    static class RunServiceConfiguration {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        }

        @Bean
        MailRunRepository store() {
            return mock(MailRunRepository.class);
        }

        @Bean
        MailImportOutboxPort outbox() {
            return mock(MailImportOutboxPort.class);
        }
    }
}
