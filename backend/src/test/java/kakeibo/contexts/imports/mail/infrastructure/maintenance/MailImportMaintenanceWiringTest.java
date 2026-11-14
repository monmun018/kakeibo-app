package kakeibo.contexts.imports.mail.infrastructure.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import kakeibo.contexts.imports.mail.application.MailRunRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailCandidateRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailRunJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

/**
 * Verifies that every scheduled Mail Import maintenance component has an explicit Spring
 * constructor.
 */
class MailImportMaintenanceWiringTest {

    @Test
    void springCreatesEveryMaintenanceComponent() {
        try (var context = new AnnotationConfigApplicationContext(MaintenanceConfiguration.class)) {
            assertThat(context.getBean(MailImportRetentionJob.class)).isNotNull();
            assertThat(context.getBean(MailImportRunWatchdog.class)).isNotNull();
            assertThat(context.getBean(MailImportRetryDispatcher.class)).isNotNull();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(
            basePackageClasses = MailImportRetentionJob.class,
            useDefaultFilters = false,
            includeFilters =
                    @ComponentScan.Filter(
                            type = FilterType.ASSIGNABLE_TYPE,
                            classes = {
                                MailImportRetentionJob.class,
                                MailImportRunWatchdog.class,
                                MailImportRetryDispatcher.class
                            }))
    static class MaintenanceConfiguration {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
        }

        @Bean
        JpaMailCandidateRepository candidateStore() {
            return mock(JpaMailCandidateRepository.class);
        }

        @Bean
        MailRunJpaRepository runRepository() {
            return mock(MailRunJpaRepository.class);
        }

        @Bean
        MailRunRepository runStore() {
            return mock(MailRunRepository.class);
        }
    }
}
