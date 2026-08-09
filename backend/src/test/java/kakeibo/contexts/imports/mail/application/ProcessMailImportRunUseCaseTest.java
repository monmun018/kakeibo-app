package kakeibo.contexts.imports.mail.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.ImportWindow;
import kakeibo.contexts.imports.mail.application.port.MailImportRunItemStore;
import kakeibo.contexts.imports.mail.application.port.MailImportRunStore;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import org.junit.jupiter.api.Test;

class ProcessMailImportRunUseCaseTest {
  @Test
  void deadlineStopsBeforeAnyGmailNetworkCallAndMarksRunPartial() {
    MailImportRunStore runs = mock(MailImportRunStore.class);
    MailImportRunItemStore items = mock(MailImportRunItemStore.class);
    EmailInboxPort inbox = mock(EmailInboxPort.class);
    UUID runId = UUID.randomUUID();
    UUID worker = UUID.randomUUID();
    OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
    ClaimedRunSlice slice =
        new ClaimedRunSlice(
            runId,
            1,
            worker,
            now,
            UUID.randomUUID(),
            UUID.randomUUID(),
            "alias@example.com",
            new ImportWindow(now.minusDays(14), now),
            null,
            0,
            100);
    when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
    ProcessMailImportRunUseCase useCase =
        new ProcessMailImportRunUseCase(
            runs,
            items,
            inbox,
            List.of(),
            new SimpleMeterRegistry(),
            Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

    useCase.process(runId);

    verify(runs)
        .completeAndAppendContinuationInNewTransaction(
            any(),
            org.mockito.ArgumentMatchers.isNull(),
            org.mockito.ArgumentMatchers.eq(RunStatus.PARTIAL),
            any());
    org.mockito.Mockito.verifyNoInteractions(inbox);
  }
}
