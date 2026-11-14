package kakeibo.contexts.ledger.account.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountDeletionOperationJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountDeletionOperationRepository;
import kakeibo.contexts.ledger.account.infrastructure.persistence.JpaAccountUsage;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionEvents;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class AccountServiceWiringTest {
    @Test
    void accountComponentsWireWithTheApplicationJacksonMapper() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(IdentityUserDirectory.class, () -> mock(IdentityUserDirectory.class));
            context.registerBean(AccountRepository.class, () -> mock(AccountRepository.class));
            context.registerBean(
                    AccountSourceCleanupRepository.class, () -> mock(AccountSourceCleanupRepository.class));
            context.registerBean(TransactionCommands.class, () -> mock(TransactionCommands.class));
            context.registerBean(
                    TransactionQueryRepository.class, () -> mock(TransactionQueryRepository.class));
            context.registerBean(
                    AccountDeletionFactsProvider.class, () -> mock(AccountDeletionFactsProvider.class));
            context.registerBean(
                    AccountDeletionOperationJpaRepository.class,
                    () -> mock(AccountDeletionOperationJpaRepository.class));
            context.registerBean(
                    TransactionJpaRepository.class, () -> mock(TransactionJpaRepository.class));
            context.registerBean(AccountJpaRepository.class, () -> mock(AccountJpaRepository.class));
            context.registerBean(
                    ObjectMapper.class, () -> JsonMapper.builder().build());
            context.registerBean(
                    AccountDeletionBackupVerifier.class, () -> mock(AccountDeletionBackupVerifier.class));
            context.registerBean(
                    TransactionEvents.class,
                    () -> mock(TransactionEvents.class));
            context.register(
                    AccountCommandService.class,
                    AccountDeletionCommandService.class,
                    AccountQueryService.class,
                    JpaAccountUsage.class,
                    JpaAccountDeletionOperationRepository.class);
            context.refresh();
            assertThat(context.getBean(AccountCommandService.class)).isNotNull();
            assertThat(context.getBean(AccountDeletionCommandService.class)).isNotNull();
            assertThat(context.getBean(AccountQueryService.class)).isNotNull();
        }
    }
}
