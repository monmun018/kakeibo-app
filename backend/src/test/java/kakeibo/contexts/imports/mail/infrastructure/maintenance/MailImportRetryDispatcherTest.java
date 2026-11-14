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
import kakeibo.contexts.imports.mail.application.MailRunRepository;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailImportRunEntity;
import kakeibo.contexts.imports.mail.infrastructure.persistence.MailRunJpaRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class MailImportRetryDispatcherTest {
    @Test
    void queuesEachDueRetryThroughTheAtomicStoreTransition() {
        MailRunJpaRepository repository = mock(MailRunJpaRepository.class);
        MailRunRepository store = mock(MailRunRepository.class);
        MailImportRunEntity run = new MailImportRunEntity();
        run.setId(UUID.randomUUID());
        when(repository.findRetryEligibleForUpdate(any(), any())).thenReturn(List.of(run));
        MailImportRetryDispatcher dispatcher =
                new MailImportRetryDispatcher(
                        repository, store, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

        dispatcher.dispatchDueRetries();

        verify(store)
                .claimEligibleRetryAndAppendInNewTransaction(
                        ArgumentMatchers.eq(run.getId()), any());
    }
}
