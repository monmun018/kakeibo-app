package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import kakeibo.contexts.imports.mail.application.port.AuthenticityFailed;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPermanentException;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.EmailInboxUnavailableException;
import kakeibo.contexts.imports.mail.application.port.EmailPage;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailFetchResult;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.application.port.MailImportProvider;
import kakeibo.contexts.imports.mail.application.port.OversizedExternalEmail;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.ProviderProbeResult;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import kakeibo.platform.config.MailImportProperties;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class MailImportRunProcessorTest {
    @Test
    void rawPayloadOverTheLimitAfterAnUnderestimateIsAuditedAndDoesNotAbortFollowingMessages() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        ExternalEmail valid =
                new ExternalEmail(
                        "valid", now, List.of("alias@example.com"), null, "valid-fingerprint", "s", "p", null);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("too-large", "valid"), null));
        when(inbox.getMetadataBatch(any(), any()))
                .thenReturn(List.of(metadata("too-large", now), metadata("valid", now)));
        when(inbox.getRawMessageBatch(any(), any()))
                .thenReturn(
                        List.<ExternalEmailFetchResult>of(new OversizedExternalEmail("too-large"), valid));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.CREATED);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(items)
                .recordOutcomeInNewTransaction(
                        org.mockito.ArgumentMatchers.eq(slice),
                        org.mockito.ArgumentMatchers.eq("too-large"),
                        any(),
                        org.mockito.ArgumentMatchers.eq(
                                kakeibo.contexts.imports.mail.application.port.MessageOutcome.MESSAGE_TOO_LARGE),
                        org.mockito.ArgumentMatchers.eq("MESSAGE_TOO_LARGE"),
                        org.mockito.ArgumentMatchers.isNull());
        verify(items)
                .recordOutcomeInNewTransaction(
                        org.mockito.ArgumentMatchers.eq(slice),
                        org.mockito.ArgumentMatchers.eq("valid"),
                        org.mockito.ArgumentMatchers.eq("valid-fingerprint"),
                        any(),
                        any(),
                        any());
    }

    @Test
    void oneMiBMetadataIsAuditedAsTooLargeWithoutFetchingRawContent() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("exactly-one-mib"), null));
        when(inbox.getMetadataBatch(any(), any()))
                .thenReturn(
                        List.of(
                                new ExternalEmailMetadata(
                                        "exactly-one-mib", now, List.of("alias@example.com"), 1_048_576, null)));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.CREATED);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(items)
                .recordOutcomeInNewTransaction(
                        org.mockito.ArgumentMatchers.eq(slice),
                        org.mockito.ArgumentMatchers.eq("exactly-one-mib"),
                        any(),
                        org.mockito.ArgumentMatchers.eq(
                                kakeibo.contexts.imports.mail.application.port.MessageOutcome.MESSAGE_TOO_LARGE),
                        org.mockito.ArgumentMatchers.eq("MESSAGE_TOO_LARGE"),
                        org.mockito.ArgumentMatchers.isNull());
        verify(inbox, never()).getRawMessageBatch(any(), any());
    }

    @Test
    void capAtFourHundredNinetyNinePersistsOnlyOneMetadataOutcomeThenTerminatesPartial() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice base = liveSlice(now, 0);
        ClaimedRunSlice slice =
                new ClaimedRunSlice(
                        base.runId(),
                        base.leaseGeneration(),
                        base.leaseOwner(),
                        base.sliceDeadline(),
                        base.userId(),
                        base.connectionId(),
                        base.alias(),
                        base.window(),
                        "current-page",
                        499,
                        1,
                        base.runDeadline(),
                        base.attemptCount(),
                        base.startedAt());
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("500", "501"), "next-page"));
        when(inbox.getMetadataBatch(any(), any()))
                .thenReturn(
                        List.of(
                                new ExternalEmailMetadata(
                                        "500", now, List.of("alias@example.com"), 1_048_576, null),
                                new ExternalEmailMetadata(
                                        "501", now, List.of("alias@example.com"), 1_048_576, null)));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.CREATED);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(items, times(1)).recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any());
        verify(runs).completeAndAppendContinuationInNewTransaction(slice, null, RunStatus.PARTIAL, now);
        verify(inbox, never()).getRawMessageBatch(any(), any());
    }

    @Test
    void runDeadlineDuringAPageTerminatesPartialWithoutContinuationToken() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime started = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice base = liveSlice(started, 0);
        ClaimedRunSlice slice =
                new ClaimedRunSlice(
                        base.runId(),
                        base.leaseGeneration(),
                        base.leaseOwner(),
                        started.plusMinutes(1),
                        base.userId(),
                        base.connectionId(),
                        base.alias(),
                        base.window(),
                        "current-page",
                        0,
                        100,
                        started.plusSeconds(1),
                        0,
                        started);
        MutableClock clock = new MutableClock(started.toInstant());
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenReturn(new EmailPage(List.of("first", "second"), "next-page"));
        when(inbox.getMetadataBatch(any(), any()))
                .thenReturn(List.of(metadata("first", started), metadata("second", started)));
        when(inbox.getRawMessageBatch(any(), any()))
                .thenReturn(
                        List.of(
                                new ExternalEmail(
                                        "first", started, List.of("alias@example.com"), null, "first", "s", "p", null),
                                new ExternalEmail(
                                        "second",
                                        started,
                                        List.of("alias@example.com"),
                                        null,
                                        "second",
                                        "s",
                                        "p",
                                        null)));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenAnswer(
                        invocation -> {
                            clock.advanceSeconds(1);
                            return RecordOutcomeResult.CREATED;
                        });

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        clock)
                .process(slice.runId());

        verify(runs)
                .completeAndAppendContinuationInNewTransaction(
                        slice, null, RunStatus.PARTIAL, started.plusSeconds(1));
        verify(items, times(1)).recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any());
    }

    @Test
    void sliceStopAfterPartOfAPageQueuesTheSamePageTokenInsteadOfSkippingRemainingIds() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice firstSlice = liveSlice(now, 0);
        firstSlice =
                new ClaimedRunSlice(
                        firstSlice.runId(),
                        firstSlice.leaseGeneration(),
                        firstSlice.leaseOwner(),
                        now.plusSeconds(60),
                        firstSlice.userId(),
                        firstSlice.connectionId(),
                        firstSlice.alias(),
                        firstSlice.window(),
                        "current-page",
                        0,
                        100,
                        firstSlice.runDeadline(),
                        firstSlice.attemptCount(),
                        firstSlice.startedAt());
        OffsetDateTime redeliveryStarted = now.plusSeconds(60);
        ClaimedRunSlice redeliverySlice =
                new ClaimedRunSlice(
                        firstSlice.runId(),
                        2,
                        UUID.randomUUID(),
                        redeliveryStarted.plusSeconds(60),
                        firstSlice.userId(),
                        firstSlice.connectionId(),
                        firstSlice.alias(),
                        firstSlice.window(),
                        "current-page",
                        50,
                        100,
                        redeliveryStarted.plusMinutes(9),
                        0,
                        redeliveryStarted);
        when(runs.claimSlice(any(), any(), any(), any()))
                .thenReturn(Optional.of(firstSlice), Optional.of(redeliverySlice));
        List<String> page = java.util.stream.IntStream.range(0, 100).mapToObj(i -> "id-" + i).toList();
        when(inbox.search(any(), any())).thenReturn(new EmailPage(page, "next-page"));
        when(inbox.getMetadataBatch(any(), any()))
                .thenAnswer(
                        invocation ->
                                ((List<String>) invocation.getArgument(0))
                                        .stream().map(id -> metadata(id, now)).toList());
        when(inbox.getRawMessageBatch(any(), any()))
                .thenAnswer(
                        invocation ->
                                ((List<String>) invocation.getArgument(0))
                                        .stream()
                                                .map(
                                                        id ->
                                                                new ExternalEmail(
                                                                        id,
                                                                        now,
                                                                        List.of("alias@example.com"),
                                                                        null,
                                                                        "fingerprint-" + id,
                                                                        "s",
                                                                        "r",
                                                                        null))
                                                .toList());
        MutableClock clock = new MutableClock(now.toInstant());
        when(runs.renewLeaseInNewTransaction(any(), any(), any())).thenReturn(true);
        java.util.Set<String> persistedFingerprints = new java.util.HashSet<>();
        java.util.concurrent.atomic.AtomicInteger outcomes =
                new java.util.concurrent.atomic.AtomicInteger();
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenAnswer(
                        invocation -> {
                            if (outcomes.incrementAndGet() == 50) clock.advanceSeconds(60);
                            String fingerprint = invocation.getArgument(2);
                            return persistedFingerprints.add(fingerprint)
                                    ? RecordOutcomeResult.CREATED
                                    : RecordOutcomeResult.DUPLICATE;
                        });

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        clock)
                .process(firstSlice.runId());
        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(redeliveryStarted.toInstant(), ZoneOffset.UTC))
                .process(firstSlice.runId());

        verify(runs)
                .completeAndAppendContinuationInNewTransaction(
                        firstSlice, "current-page", RunStatus.PARTIAL, now.plusSeconds(60));
        assertThat(persistedFingerprints).hasSize(100);
        org.mockito.ArgumentCaptor<EmailSearchRequest> searches =
                org.mockito.ArgumentCaptor.forClass(EmailSearchRequest.class);
        verify(inbox, times(2)).search(searches.capture(), any());
        assertThat(searches.getAllValues())
                .extracting(EmailSearchRequest::pageToken)
                .containsExactly("current-page", "current-page");
    }

    @Test
    void claimedImportIdIsExpandedToTheConfiguredForwardingAddressForSearchAndRouting() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        String importId = "ABCDEFGHJKMNPQRSTVWZ";
        ClaimedRunSlice slice =
                new ClaimedRunSlice(
                        UUID.randomUUID(),
                        1,
                        UUID.randomUUID(),
                        now.plusSeconds(60),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        importId,
                        new ImportWindow(now.minusDays(14), now),
                        null,
                        0,
                        100,
                        now.plusMinutes(10),
                        0,
                        now);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("message"), null));
        when(inbox.getMetadataBatch(any(), any()))
                .thenReturn(
                        List.of(
                                new ExternalEmailMetadata(
                                        "message",
                                        now,
                                        List.of("mail-import+ABCDEFGHJKMNPQRSTVWZ@example.invalid"),
                                        1,
                                        null)));
        when(inbox.getRawMessageBatch(any(), any())).thenReturn(List.of());
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.CREATED);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                        enabledProperties())
                .process(slice.runId());

        org.mockito.ArgumentCaptor<EmailSearchRequest> request =
                org.mockito.ArgumentCaptor.forClass(EmailSearchRequest.class);
        verify(inbox).search(request.capture(), any());
        assertThat(request.getValue().deliveredTo())
                .isEqualTo("mail-import+ABCDEFGHJKMNPQRSTVWZ@example.invalid");
        verify(inbox).getRawMessageBatch(eq(List.of("message")), any());
    }

    @Test
    void trustedParsedMessageActivatesTheSetupReadyConnectionAfterItIsRecorded() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        MailConnectionRepository connections = mock(MailConnectionRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        MailImportProvider provider = mock(MailImportProvider.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        ExternalEmail email =
                new ExternalEmail(
                        "trusted",
                        now,
                        List.of("alias@example.com"),
                        null,
                        "fingerprint",
                        "subject",
                        "raw",
                        null);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("trusted"), null));
        when(inbox.getMetadataBatch(any(), any())).thenReturn(List.of(metadata("trusted", now)));
        when(inbox.getRawMessageBatch(any(), any())).thenReturn(List.of(email));
        when(provider.probe(email)).thenReturn(new ProviderProbeResult("MERCARI", true));
        when(provider.process(email)).thenReturn(parsed(now));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.CREATED);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of(provider)),
                        connections,
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(connections).activateIfSetupReady(slice.connectionId());
    }

    @Test
    void duplicateParsedProviderEventDoesNotActivateTheSetupReadyConnection() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        MailConnectionRepository connections = mock(MailConnectionRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        MailImportProvider provider = mock(MailImportProvider.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        ExternalEmail email =
                new ExternalEmail(
                        "duplicate",
                        now,
                        List.of("alias@example.com"),
                        null,
                        "fingerprint",
                        "subject",
                        "raw",
                        null);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("duplicate"), null));
        when(inbox.getMetadataBatch(any(), any())).thenReturn(List.of(metadata("duplicate", now)));
        when(inbox.getRawMessageBatch(any(), any())).thenReturn(List.of(email));
        when(provider.probe(email)).thenReturn(new ProviderProbeResult("MERCARI", true));
        when(provider.process(email)).thenReturn(parsed(now));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.DUPLICATE);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of(provider)),
                        connections,
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(connections, never()).activateIfSetupReady(any());
    }

    @Test
    void unsupportedOrUnauthenticatedMessagesNeverActivateTheConnection() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        MailConnectionRepository connections = mock(MailConnectionRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        MailImportProvider provider = mock(MailImportProvider.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        ExternalEmail email =
                new ExternalEmail(
                        "untrusted",
                        now,
                        List.of("alias@example.com"),
                        null,
                        "fingerprint",
                        "subject",
                        "raw",
                        null);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("untrusted"), null));
        when(inbox.getMetadataBatch(any(), any())).thenReturn(List.of(metadata("untrusted", now)));
        when(inbox.getRawMessageBatch(any(), any())).thenReturn(List.of(email));
        when(provider.probe(email)).thenReturn(new ProviderProbeResult("MERCARI", true));
        when(provider.process(email)).thenReturn(new AuthenticityFailed());
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.CREATED);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of(provider)),
                        connections,
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(connections, never()).activateIfSetupReady(any());
    }

    @Test
    void capCountsADurablyAuditedDuplicateEventAndLeavesTheFiveHundredAndFirstUntouched() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice =
                new ClaimedRunSlice(
                        UUID.randomUUID(),
                        1,
                        UUID.randomUUID(),
                        now.plusSeconds(60),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "alias@example.com",
                        new ImportWindow(now.minusDays(14), now),
                        "prior-page",
                        499,
                        1,
                        now.plusMinutes(10),
                        0,
                        now);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenReturn(new EmailPage(List.of("five-hundred", "five-oh-one"), "next-page"));
        when(inbox.getMetadataBatch(any(), any()))
                .thenReturn(List.of(metadata("five-hundred", now), metadata("five-oh-one", now)));
        when(inbox.getRawMessageBatch(org.mockito.ArgumentMatchers.eq(List.of("five-hundred")), any()))
                .thenReturn(
                        List.of(
                                new ExternalEmail(
                                        "five-hundred",
                                        now,
                                        List.of("alias@example.com"),
                                        null,
                                        "fingerprint-500",
                                        "subject",
                                        "raw",
                                        null)));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.RECORDED_DUPLICATE_EVENT);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(inbox)
                .getRawMessageBatch(org.mockito.ArgumentMatchers.eq(List.of("five-hundred")), any());
        verify(items, never())
                .recordOutcomeInNewTransaction(
                        any(), org.mockito.ArgumentMatchers.eq("five-oh-one"), any(), any(), any(), any());
        verify(runs).completeAndAppendContinuationInNewTransaction(slice, null, RunStatus.PARTIAL, now);
    }

    @Test
    void exhaustedCapMarksPartialBeforeSearchAndMakesNoNetworkCall() {
        MailRunRepository runs = mock(MailRunRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice base = liveSlice(now, 0);
        ClaimedRunSlice exhausted =
                new ClaimedRunSlice(
                        base.runId(),
                        base.leaseGeneration(),
                        base.leaseOwner(),
                        base.sliceDeadline(),
                        base.userId(),
                        base.connectionId(),
                        base.alias(),
                        base.window(),
                        "must-not-continue",
                        500,
                        0,
                        base.runDeadline(),
                        base.attemptCount(),
                        base.startedAt());
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(exhausted));

        new MailImportRunProcessor(
                        runs,
                        mock(MailRunItemRepository.class),
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(exhausted.runId());

        verify(runs)
                .completeAndAppendContinuationInNewTransaction(exhausted, null, RunStatus.PARTIAL, now);
        org.mockito.Mockito.verifyNoInteractions(inbox);
    }

    @Test
    void redeliveryOfTerminalPartialRunCannotClaimAndMakesNoNetworkCall() {
        MailRunRepository runs = mock(MailRunRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        UUID runId = UUID.randomUUID();
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.empty());

        new MailImportRunProcessor(
                        runs,
                        mock(MailRunItemRepository.class),
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(runId);

        org.mockito.Mockito.verifyNoInteractions(inbox);
        verify(runs, never()).completeAndAppendContinuationInNewTransaction(any(), any(), any(), any());
    }

    @Test
    void renewsTheSameFenceBeforeRawFetchAfterFortyFiveSecondsAndContinuesOutsideTransaction() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime started = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(started, 0);
        MutableClock clock = new MutableClock(started.toInstant());
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(runs.renewLeaseInNewTransaction(org.mockito.ArgumentMatchers.eq(slice), any(), any()))
                .thenReturn(true);
        when(inbox.search(any(), any()))
                .thenAnswer(
                        call -> {
                            org.assertj.core.api.Assertions.assertThat(
                                            TransactionSynchronizationManager.isActualTransactionActive())
                                    .isFalse();
                            return new EmailPage(List.of("message"), null);
                        });
        when(inbox.getMetadataBatch(any(), any()))
                .thenAnswer(
                        call -> {
                            org.assertj.core.api.Assertions.assertThat(
                                            TransactionSynchronizationManager.isActualTransactionActive())
                                    .isFalse();
                            clock.advanceSeconds(45);
                            return List.of(metadata("message", started));
                        });
        when(inbox.getRawMessageBatch(any(), any()))
                .thenAnswer(
                        call -> {
                            org.assertj.core.api.Assertions.assertThat(
                                            TransactionSynchronizationManager.isActualTransactionActive())
                                    .isFalse();
                            return List.of();
                        });

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        clock,
                        new Random(1))
                .process(slice.runId());

        verify(runs)
                .renewLeaseInNewTransaction(slice, started.plusSeconds(45), started.plusSeconds(120));
        verify(inbox).getRawMessageBatch(org.mockito.ArgumentMatchers.eq(List.of("message")), any());
        verify(runs)
                .completeAndAppendContinuationInNewTransaction(
                        org.mockito.ArgumentMatchers.eq(slice),
                        org.mockito.ArgumentMatchers.isNull(),
                        org.mockito.ArgumentMatchers.eq(RunStatus.SUCCEEDED),
                        org.mockito.ArgumentMatchers.eq(started.plusSeconds(45)));
    }

    @Test
    void failedRenewalAtTheFortyFiveSecondBoundaryStopsBeforeRawFetchOrAnyLaterWrite() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime started = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(started, 0);
        MutableClock clock = new MutableClock(started.toInstant());
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("message"), "next-page"));
        when(inbox.getMetadataBatch(any(), any()))
                .thenAnswer(
                        call -> {
                            clock.advanceSeconds(45);
                            return List.of(metadata("message", started));
                        });

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        clock,
                        new Random(1))
                .process(slice.runId());

        verify(runs)
                .renewLeaseInNewTransaction(slice, started.plusSeconds(45), started.plusSeconds(120));
        verify(inbox, never()).getRawMessageBatch(any(), any());
        verify(items, never()).recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any());
        verify(runs, never()).completeAndAppendContinuationInNewTransaction(any(), any(), any(), any());
        verify(inbox, times(1))
                .getMetadataBatch(org.mockito.ArgumentMatchers.eq(List.of("message")), any());
    }

    @Test
    void expiredQueuedRunWithContinuationTokenStopsBeforeAnyGmailNetworkCallAndClearsToken() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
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
                        "resume-page",
                        0,
                        100);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        MailImportRunProcessor useCase =
                new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

        useCase.process(runId);

        verify(runs).completeAndAppendContinuationInNewTransaction(slice, null, RunStatus.PARTIAL, now);
        org.mockito.Mockito.verifyNoInteractions(inbox);
    }

    @Test
    void sliceExpirationExceptionOnInitialPageQueuesContinuationAndSkipsProcessedIdsOnNextSlice() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice firstSlice = liveSlice(now, 0);
        OffsetDateTime secondStarted = now.plusSeconds(60);
        ClaimedRunSlice secondSlice =
                new ClaimedRunSlice(
                        firstSlice.runId(),
                        2,
                        UUID.randomUUID(),
                        secondStarted.plusSeconds(60),
                        firstSlice.userId(),
                        firstSlice.connectionId(),
                        firstSlice.alias(),
                        firstSlice.window(),
                        null,
                        50,
                        450,
                        firstSlice.runDeadline(),
                        0,
                        secondStarted);
        when(runs.claimSlice(any(), any(), any(), any()))
                .thenReturn(Optional.of(firstSlice), Optional.of(secondSlice));
        List<String> page = java.util.stream.IntStream.range(0, 95).mapToObj(i -> "id-" + i).toList();
        when(inbox.search(any(), any())).thenReturn(new EmailPage(page, null));
        MutableClock clock = new MutableClock(now.toInstant());
        when(inbox.getMetadataBatch(any(), any()))
                .thenAnswer(
                        invocation -> {
                            List<String> requested = invocation.getArgument(0);
                            return requested.stream().map(id -> metadata(id, now)).toList();
                        });
        when(inbox.getRawMessageBatch(any(), any()))
                .thenAnswer(
                        invocation -> {
                            List<String> requested = invocation.getArgument(0);
                            if (requested.contains("id-50") && clock.instant().equals(now.toInstant())) {
                                clock.advanceSeconds(60);
                                throw new kakeibo.contexts.imports.mail.application.port
                                        .EmailSliceExpiredException();
                            }
                            return requested.stream()
                                    .map(
                                            id ->
                                                    new ExternalEmail(
                                                            id,
                                                            now,
                                                            List.of("alias@example.com"),
                                                            null,
                                                            "fingerprint-" + id,
                                                            "s",
                                                            "r",
                                                            null))
                                    .toList();
                        });
        java.util.Set<String> processedExternalIds = new java.util.LinkedHashSet<>();
        when(items.findProcessedExternalMessageIds(firstSlice.runId(), firstSlice.userId()))
                .thenAnswer(invocation -> java.util.Set.copyOf(processedExternalIds));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenAnswer(
                        invocation -> {
                            String externalId = invocation.getArgument(1);
                            return processedExternalIds.add(externalId)
                                    ? RecordOutcomeResult.CREATED
                                    : RecordOutcomeResult.DUPLICATE;
                        });

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        clock)
                .process(firstSlice.runId());
        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(secondStarted.toInstant(), ZoneOffset.UTC))
                .process(firstSlice.runId());

        verify(runs)
                .completeAndAppendContinuationInNewTransaction(
                        firstSlice, null, RunStatus.QUEUED, now.plusSeconds(60));
        verify(runs)
                .completeAndAppendContinuationInNewTransaction(
                        secondSlice, null, RunStatus.SUCCEEDED, secondStarted);
        assertThat(processedExternalIds).hasSize(95);
        verify(inbox, times(1)).getMetadataBatch(eq(page.subList(0, 50)), any());
        verify(inbox, times(2)).getMetadataBatch(eq(page.subList(50, 95)), any());
    }

    @Test
    void sliceExpiredExceptionAfterFailedLeaseRenewalInControlCallbackDoesNotCompleteSlice() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime started = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(started, 0);
        MutableClock clock = new MutableClock(started.toInstant());
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(runs.renewLeaseInNewTransaction(any(), any(), any())).thenReturn(false);
        when(inbox.search(any(), any())).thenReturn(new EmailPage(List.of("message"), null));
        when(inbox.getMetadataBatch(any(), any()))
                .thenAnswer(
                        invocation -> {
                            kakeibo.contexts.imports.mail.application.port.EmailRequestControl control =
                                    invocation.getArgument(1);
                            clock.advanceSeconds(45);
                            if (!control.mayStartRequest()) {
                                throw new kakeibo.contexts.imports.mail.application.port
                                        .EmailSliceExpiredException();
                            }
                            return List.of();
                        });

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        clock)
                .process(slice.runId());

        verify(runs)
                .renewLeaseInNewTransaction(slice, started.plusSeconds(45), started.plusSeconds(120));
        verify(runs, never()).completeAndAppendContinuationInNewTransaction(any(), any(), any(), any());
    }

    @Test
    void transientFailureOnSecondAttemptUsesExactExponentialJitterSchedule() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 1);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenThrow(new EmailInboxUnavailableException(new RuntimeException()));
        Random random = mock(Random.class);
        when(random.nextInt(1000)).thenReturn(321);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                        random)
                .process(slice.runId());

        verify(runs)
                .failRetryablyAndReleaseLeaseInNewTransaction(
                        slice, 2, now.plusSeconds(2).plusNanos(321_000_000L), FailureClass.GMAIL_TRANSIENT);
    }

    @Test
    void transientFailureOnFirstAttemptUsesOneSecondPlusExactJitterSchedule() {
        MailRunRepository runs = mock(MailRunRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenThrow(new EmailInboxUnavailableException(new RuntimeException()));
        Random random = mock(Random.class);
        when(random.nextInt(1000)).thenReturn(17);

        new MailImportRunProcessor(
                        runs,
                        mock(MailRunItemRepository.class),
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                        random)
                .process(slice.runId());

        verify(runs)
                .failRetryablyAndReleaseLeaseInNewTransaction(
                        slice, 1, now.plusSeconds(1).plusNanos(17_000_000L), FailureClass.GMAIL_TRANSIENT);
    }

    @Test
    void permanentFailureIsPassedToTheTerminalFailureTransition() {
        MailRunRepository runs = mock(MailRunRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenThrow(new EmailInboxPermanentException(new RuntimeException()));

        new MailImportRunProcessor(
                        runs,
                        mock(MailRunItemRepository.class),
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                        new Random(1))
                .process(slice.runId());

        verify(runs)
                .failRetryablyAndReleaseLeaseInNewTransaction(
                        org.mockito.ArgumentMatchers.eq(slice),
                        org.mockito.ArgumentMatchers.eq(1),
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.eq(FailureClass.GMAIL_PERMANENT));
    }

    @Test
    void gmailSearchMetadataAndRawRunOutsideSpringTransactions() {
        MailRunRepository runs = mock(MailRunRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenAnswer(
                        call -> {
                            org.assertj.core.api.Assertions.assertThat(
                                            TransactionSynchronizationManager.isActualTransactionActive())
                                    .isFalse();
                            return new EmailPage(List.of("message"), null);
                        });
        when(inbox.getMetadataBatch(any(), any()))
                .thenAnswer(
                        call -> {
                            org.assertj.core.api.Assertions.assertThat(
                                            TransactionSynchronizationManager.isActualTransactionActive())
                                    .isFalse();
                            return List.of();
                        });

        new MailImportRunProcessor(
                        runs,
                        mock(MailRunItemRepository.class),
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(inbox, never()).getRawMessageBatch(any(), any());
    }

    @Test
    void crossRunPreFilterRecordsReusableMessagesWithoutFetchingGmailMetadataOrRaw() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenReturn(new EmailPage(List.of("known-unsupported", "known-confirmed", "new-id"), null));
        when(items.findReusableExternalMessages(
                        eq(slice.userId()),
                        eq(List.of("known-unsupported", "known-confirmed", "new-id")),
                        eq(now)))
                .thenReturn(
                        java.util.Map.of(
                                "known-unsupported",
                                new MailRunItemRepository.KnownExternalMessage(
                                        "known-unsupported",
                                        "fp-unsupported",
                                        kakeibo.contexts.imports.mail.application.port.MessageOutcome
                                                .UNSUPPORTED_MESSAGE_TYPE,
                                        "UNSUPPORTED_MESSAGE_TYPE"),
                                "known-confirmed",
                                new MailRunItemRepository.KnownExternalMessage(
                                        "known-confirmed",
                                        "fp-confirmed",
                                        kakeibo.contexts.imports.mail.application.port.MessageOutcome
                                                .DUPLICATE_CONFIRMED,
                                        null)));
        when(inbox.getMetadataBatch(eq(List.of("new-id")), any()))
                .thenReturn(List.of(metadata("new-id", now)));
        when(inbox.getRawMessageBatch(eq(List.of("new-id")), any()))
                .thenReturn(
                        List.of(
                                new ExternalEmail(
                                        "new-id",
                                        now,
                                        List.of("alias@example.com"),
                                        null,
                                        "fp-new",
                                        "subject",
                                        "raw",
                                        null)));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenReturn(RecordOutcomeResult.CREATED);

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .process(slice.runId());

        verify(items)
                .recordOutcomeInNewTransaction(
                        slice,
                        "known-unsupported",
                        "fp-unsupported",
                        kakeibo.contexts.imports.mail.application.port.MessageOutcome.UNSUPPORTED_MESSAGE_TYPE,
                        "UNSUPPORTED_MESSAGE_TYPE",
                        null);
        verify(items)
                .recordOutcomeInNewTransaction(
                        slice,
                        "known-confirmed",
                        "fp-confirmed",
                        kakeibo.contexts.imports.mail.application.port.MessageOutcome.DUPLICATE_CONFIRMED,
                        null,
                        null);
        verify(inbox).getMetadataBatch(eq(List.of("new-id")), any());
        verify(inbox).getRawMessageBatch(eq(List.of("new-id")), any());
    }

    @Test
    void transientFailureWithExplicitRetryAfterSchedulesNextAttemptAtGoogleTimestampPlusJitter() {
        MailRunRepository runs = mock(MailRunRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        OffsetDateTime googleRetryAfter = now.plusSeconds(42);
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenThrow(new EmailInboxUnavailableException(new RuntimeException(), googleRetryAfter));
        Random random = mock(Random.class);
        when(random.nextInt(1000)).thenReturn(250);

        new MailImportRunProcessor(
                        runs,
                        mock(MailRunItemRepository.class),
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                        random)
                .process(slice.runId());

        verify(runs)
                .failRetryablyAndReleaseLeaseInNewTransaction(
                        slice, 1, googleRetryAfter.plusNanos(250_000_000L), FailureClass.GMAIL_TRANSIENT);
    }

    @Test
    void partialRawBatchPreservesCompletedOutcomesAndQueuesContinuation() {
        MailRunRepository runs = mock(MailRunRepository.class);
        MailRunItemRepository items = mock(MailRunItemRepository.class);
        EmailInboxPort inbox = mock(EmailInboxPort.class);
        OffsetDateTime now = OffsetDateTime.ofInstant(Instant.EPOCH, ZoneOffset.UTC);
        ClaimedRunSlice slice = liveSlice(now, 0);
        MutableClock clock = new MutableClock(now.toInstant());
        when(runs.claimSlice(any(), any(), any(), any())).thenReturn(Optional.of(slice));
        when(inbox.search(any(), any()))
                .thenReturn(new EmailPage(List.of("msg-1", "msg-2", "msg-3"), null));
        when(items.findReusableExternalMessages(any(), any(), any())).thenReturn(java.util.Map.of());
        when(inbox.getMetadataBatch(any(), any()))
                .thenReturn(
                        List.of(metadata("msg-1", now), metadata("msg-2", now), metadata("msg-3", now)));
        when(inbox.getRawMessageBatch(eq(List.of("msg-1", "msg-2", "msg-3")), any()))
                .thenReturn(
                        List.of(
                                new ExternalEmail(
                                        "msg-1", now, List.of("alias@example.com"), null, "fp-1", "s", "r", null),
                                new ExternalEmail(
                                        "msg-2", now, List.of("alias@example.com"), null, "fp-2", "s", "r", null)));
        when(items.recordOutcomeInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenAnswer(
                        invocation -> {
                            if ("msg-2".equals(invocation.getArgument(1))) {
                                clock.advanceSeconds(60);
                            }
                            return RecordOutcomeResult.CREATED;
                        });

        new MailImportRunProcessor(
                        runs,
                        items,
                        inbox,
                        new MailMessageProcessor(List.of()),
                        new SimpleMeterRegistry(),
                        clock)
                .process(slice.runId());

        verify(items)
                .recordOutcomeInNewTransaction(
                        eq(slice),
                        eq("msg-1"),
                        eq("fp-1"),
                        any(),
                        any(),
                        org.mockito.ArgumentMatchers.isNull());
        verify(items)
                .recordOutcomeInNewTransaction(
                        eq(slice),
                        eq("msg-2"),
                        eq("fp-2"),
                        any(),
                        any(),
                        org.mockito.ArgumentMatchers.isNull());
        verify(items, never())
                .recordOutcomeInNewTransaction(eq(slice), eq("msg-3"), any(), any(), any(), any());
        verify(runs)
                .completeAndAppendContinuationInNewTransaction(
                        eq(slice),
                        org.mockito.ArgumentMatchers.isNull(),
                        eq(RunStatus.QUEUED),
                        eq(now.plusSeconds(60)));
    }

    private static ClaimedRunSlice liveSlice(OffsetDateTime now, int attemptCount) {
        return new ClaimedRunSlice(
                UUID.randomUUID(),
                1,
                UUID.randomUUID(),
                now.plusSeconds(60),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "alias@example.com",
                new ImportWindow(now.minusDays(14), now),
                null,
                0,
                100,
                now.plusMinutes(10),
                attemptCount,
                now);
    }

    private static ExternalEmailMetadata metadata(String messageId, OffsetDateTime now) {
        return new ExternalEmailMetadata(messageId, now, List.of("alias@example.com"), 1, null);
    }

    private static Parsed parsed(OffsetDateTime now) {
        return new Parsed(
                "MERCARI",
                "PURCHASE",
                "transaction",
                new java.math.BigDecimal("100"),
                java.util.Currency.getInstance("JPY"),
                now,
                now.toLocalDate(),
                "Mercari",
                "MERCARD",
                java.util.Map.of(),
                null,
                "posted");
    }

    private static MailImportProperties enabledProperties() {
        MailImportProperties properties = new MailImportProperties();
        properties.setMailboxAddress("mail-import@example.invalid");
        return properties;
    }

    /** Mutable clock restricted to deterministic elapsed-time worker tests. */
    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        private MutableClock(Instant instant) {
            this.instant = new AtomicReference<>(instant);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant.get();
        }

        private void advanceSeconds(long seconds) {
            instant.updateAndGet(current -> current.plusSeconds(seconds));
        }
    }
}
