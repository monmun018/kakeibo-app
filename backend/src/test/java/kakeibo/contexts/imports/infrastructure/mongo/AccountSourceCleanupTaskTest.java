package kakeibo.contexts.imports.infrastructure.mongo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.application.port.BankSourceRegistryPort;
import kakeibo.contexts.ledger.account.application.AccountCommandService.AccountSourceCleanupRequested;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanup;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AccountSourceCleanupTaskTest {

  private AccountSourceCleanupRepository sourceCleanups;
  private BankSourceRegistryPort sourceRegistry;
  private AccountSourceCleanupTask cleanupTask;

  @BeforeEach
  void setUp() {
    sourceCleanups = mock(AccountSourceCleanupRepository.class);
    sourceRegistry = mock(BankSourceRegistryPort.class);
    cleanupTask = new AccountSourceCleanupTask(sourceCleanups, sourceRegistry);
  }

  @Test
  void cleanupFailureRemainsPendingAndScheduledRetryCompletesTask() {
    UUID userId = UUID.randomUUID();
    UUID accountId = UUID.randomUUID();
    AccountSourceCleanup cleanup = AccountSourceCleanup.pending(userId, accountId);

    when(sourceCleanups.findById(cleanup.id())).thenReturn(Optional.of(cleanup));
    when(sourceCleanups.findPendingCleanups(50)).thenReturn(List.of(cleanup));
    doThrow(new IllegalStateException("Mongo temporarily down"))
        .doNothing()
        .when(sourceRegistry)
        .purgeByAccountId(userId, accountId);

    cleanupTask.handleCleanupRequested(
        new AccountSourceCleanupRequested(cleanup.id(), userId, accountId));
    verify(sourceCleanups, never()).save(any());

    cleanupTask.runCleanupRetries();

    ArgumentCaptor<AccountSourceCleanup> saved =
        ArgumentCaptor.forClass(AccountSourceCleanup.class);
    verify(sourceCleanups).save(saved.capture());
    assertThat(saved.getValue().status()).isEqualTo(AccountSourceCleanupStatus.COMPLETED);
    assertThat(saved.getValue().completedAt()).isNotNull();
  }
}
