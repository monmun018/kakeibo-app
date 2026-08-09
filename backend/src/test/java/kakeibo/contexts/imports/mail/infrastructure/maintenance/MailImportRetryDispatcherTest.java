package kakeibo.contexts.imports.mail.infrastructure.maintenance;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.MailImportRunStore;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportRunEntity;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportRunRepository;
import org.junit.jupiter.api.Test;

class MailImportRetryDispatcherTest {
  @Test
  void queuesEachDueRetryThroughTheAtomicStoreTransition() {
    MailImportRunRepository repository = mock(MailImportRunRepository.class);
    MailImportRunStore store = mock(MailImportRunStore.class);
    MailImportRunEntity run = new MailImportRunEntity();
    run.setId(UUID.randomUUID());
    when(repository.findRetryEligibleForUpdate(any(), any())).thenReturn(List.of(run));
    MailImportRetryDispatcher dispatcher =
        new MailImportRetryDispatcher(
            repository, store, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

    dispatcher.dispatchDueRetries();

    verify(store)
        .claimEligibleRetryAndAppendInNewTransaction(
            org.mockito.ArgumentMatchers.eq(run.getId()), any());
  }
}
