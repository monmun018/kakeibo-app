package kakeibo.contexts.dataportability.backup.infrastructure;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.application.RestoreCommandService.RestoreSourceCleanupRequested;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class RestoreSourceCleanupTransactionIntegrationTest {

    @Test
    void cleanupEventRunsAfterCommitButNotAfterRollback() {
        RestoreSessionRepository restoreSessions = mock(RestoreSessionRepository.class);
        BankSourceRegistryPort sourceRegistry = mock(BankSourceRegistryPort.class);
        UUID sessionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Map<String, String> cleanupTargets = Map.of("stale-doc", "1785542400000|COMMITTED");
        RestoreSession pendingSession =
                new RestoreSession(
                                sessionId,
                                userId,
                                RestoreStrategy.CLEAN_RESTORE,
                                RestoreStatus.VALIDATED,
                                "{}",
                                "{}",
                                "/tmp/backup.zip",
                                null,
                                OffsetDateTime.now(),
                                null,
                                OffsetDateTime.now().plusHours(1))
                        .markCleanupPending(RestoreStrategy.CLEAN_RESTORE, cleanupTargets);
        when(restoreSessions.findById(sessionId)).thenReturn(Optional.of(pendingSession));

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(TransactionConfiguration.class);
            context.registerBean(RestoreSessionRepository.class, () -> restoreSessions);
            context.registerBean(BankSourceRegistryPort.class, () -> sourceRegistry);
            context.registerBean(
                    RestoreSourceCleanupTask.class,
                    () -> new RestoreSourceCleanupTask(restoreSessions, sourceRegistry));
            context.refresh();

            TransactionTemplate transactions =
                    new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            RestoreSourceCleanupRequested event = new RestoreSourceCleanupRequested(sessionId);

            transactions.executeWithoutResult(ignored -> context.publishEvent(event));

            verify(sourceRegistry).purgeSourceDocumentVersions(userId, cleanupTargets);
            verify(restoreSessions).save(ArgumentMatchers.any(RestoreSession.class));

            clearInvocations(restoreSessions, sourceRegistry);
            transactions.executeWithoutResult(
                    status -> {
                        context.publishEvent(event);
                        status.setRollbackOnly();
                    });

            verify(sourceRegistry, never())
                    .purgeSourceDocumentVersions(
                            ArgumentMatchers.any(), ArgumentMatchers.any());
            verify(restoreSessions, never()).save(ArgumentMatchers.any());
        }
    }

    @Configuration
    @EnableTransactionManagement
    static class TransactionConfiguration {

        /** Supplies a transaction manager that exercises real Spring synchronization callbacks. */
        @Bean
        PlatformTransactionManager transactionManager() {
            return new TestTransactionManager();
        }
    }

    static class TestTransactionManager extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
