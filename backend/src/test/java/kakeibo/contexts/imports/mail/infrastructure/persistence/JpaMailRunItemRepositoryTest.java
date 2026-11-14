package kakeibo.contexts.imports.mail.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.MailCandidateEvents;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.platform.id.UuidGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.ObjectMapper;

/**
 * Tests transactional candidate outcome recording, event publication, and duplicate suppression.
 */
@ExtendWith(MockitoExtension.class)
class JpaMailRunItemRepositoryTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID WORKER_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");
    private static final UUID EVENT_ID = UUID.fromString("00000000-0000-7000-8000-000000000004");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-08-30T10:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
    private static final OffsetDateTime NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock private MailRunJpaRepository runs;
    @Mock private MailRunItemJpaRepository items;
    @Mock private MailMessageJpaRepository messages;
    @Mock private MailCandidateJpaRepository candidates;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private MailCandidateEvents mailCandidateEvents;
    @Mock private UuidGenerator uuidGenerator;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private JpaMailRunItemRepository repository;

    @BeforeEach
    void setUp() {
        lenient()
                .when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());

        repository =
                new JpaMailRunItemRepository(
                        runs,
                        items,
                        messages,
                        candidates,
                        transactionManager,
                        objectMapper,
                        mailCandidateEvents,
                        uuidGenerator,
                        FIXED_CLOCK);
        repository.initializeTransactionTemplate();
    }

    @Test
    void constructorRejectsNullMailCandidateEvents() {
        assertThatThrownBy(
                        () ->
                                new JpaMailRunItemRepository(
                                        runs,
                                        items,
                                        messages,
                                        candidates,
                                        transactionManager,
                                        objectMapper,
                                        null,
                                        uuidGenerator,
                                        FIXED_CLOCK))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("mailCandidateEvents must not be null");
    }

    @Test
    void constructorRejectsNullUuidGenerator() {
        assertThatThrownBy(
                        () ->
                                new JpaMailRunItemRepository(
                                        runs,
                                        items,
                                        messages,
                                        candidates,
                                        transactionManager,
                                        objectMapper,
                                        mailCandidateEvents,
                                        null,
                                        FIXED_CLOCK))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("uuidGenerator must not be null");
    }

    @Test
    void appendsCandidateReadyEventWhenNewCandidateIsPersisted() {
        // Step 1: Prepare claimed slice and valid run state
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity runEntity = createRunEntity();
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(runEntity));
        when(items.existsByRunIdAndMessageFingerprint(RUN_ID, "fingerprint-123")).thenReturn(false);
        when(items.saveAndFlush(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(messages.findByUserIdAndMessageFingerprint(USER_ID, "fingerprint-123"))
                .thenReturn(Optional.empty());
        when(messages.save(any(MailImportMessageEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(candidates.insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any()))
                .thenReturn(1);
        when(uuidGenerator.generate()).thenReturn(EVENT_ID);

        Parsed parsed = createParsed();

        // Step 2: Record outcome
        RecordOutcomeResult result =
                repository.recordOutcomeInNewTransaction(
                        slice, "ext-msg-1", "fingerprint-123", MessageOutcome.CANDIDATE_CREATED, null, parsed);

        // Step 3: Verify candidate saved and event appended atomically with exact payload
        assertThat(result).isEqualTo(RecordOutcomeResult.CREATED);
        verify(candidates)
                .insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any());
        verify(mailCandidateEvents)
                .append(
                        argThat(
                                (MailImportCandidateReadyV1 event) ->
                                        event.eventId().equals(EVENT_ID)
                                                && event.userId().equals(USER_ID)
                                                && event.importCandidateId() != null
                                                && event.occurredAt().equals(NOW)));
    }

    @Test
    void duplicateRunItemDoesNotEmitCandidateReadyEvent() {
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity runEntity = createRunEntity();
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(runEntity));
        when(items.existsByRunIdAndMessageFingerprint(RUN_ID, "fingerprint-123")).thenReturn(true);

        RecordOutcomeResult result =
                repository.recordOutcomeInNewTransaction(
                        slice,
                        "ext-msg-1",
                        "fingerprint-123",
                        MessageOutcome.CANDIDATE_CREATED,
                        null,
                        createParsed());

        assertThat(result).isEqualTo(RecordOutcomeResult.DUPLICATE);
        verify(candidates, never())
                .insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any());
        verify(mailCandidateEvents, never()).append(any());
    }

    @Test
    void providerEventConflictOnNewMessageFingerprintUpdatesMessageOutcome() {
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity runEntity = createRunEntity();
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(runEntity));
        when(items.existsByRunIdAndMessageFingerprint(RUN_ID, "fingerprint-123")).thenReturn(false);
        when(items.saveAndFlush(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(items.save(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(messages.findByUserIdAndMessageFingerprint(USER_ID, "fingerprint-123"))
                .thenReturn(Optional.empty());
        when(messages.save(any(MailImportMessageEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Simulate conflict: insertOnConflictDoNothing returns 0
        when(candidates.insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any()))
                .thenReturn(0);

        MailImportCandidateEntity existingCandidate = new MailImportCandidateEntity();
        existingCandidate.setStatus(CandidateStatus.PENDING_REVIEW.name());
        when(candidates.findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
                        USER_ID, "MERCARI", "PURCHASE", "tx-999"))
                .thenReturn(Optional.of(existingCandidate));

        RecordOutcomeResult result =
                repository.recordOutcomeInNewTransaction(
                        slice,
                        "ext-msg-1",
                        "fingerprint-123",
                        MessageOutcome.CANDIDATE_CREATED,
                        null,
                        createParsed());

        assertThat(result).isEqualTo(RecordOutcomeResult.RECORDED_DUPLICATE_EVENT);
        verify(mailCandidateEvents, never()).append(any());
        verify(items)
                .save(argThat(item -> MessageOutcome.EXISTING_PENDING.name().equals(item.getOutcome())));
        verify(messages, org.mockito.Mockito.times(2)).save(any(MailImportMessageEntity.class));
    }

    @Test
    void providerEventConflictOnExistingMessageFingerprintPreservesOriginalMessageOutcome() {
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity runEntity = createRunEntity();
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(runEntity));
        when(items.existsByRunIdAndMessageFingerprint(RUN_ID, "fingerprint-123")).thenReturn(false);
        when(items.saveAndFlush(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(items.save(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        MailImportMessageEntity existingMessage = new MailImportMessageEntity();
        existingMessage.setId(UUID.randomUUID());
        existingMessage.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());
        when(messages.findByUserIdAndMessageFingerprint(USER_ID, "fingerprint-123"))
                .thenReturn(Optional.of(existingMessage));

        // Simulate conflict: insertOnConflictDoNothing returns 0
        when(candidates.insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any()))
                .thenReturn(0);

        MailImportCandidateEntity existingCandidate = new MailImportCandidateEntity();
        existingCandidate.setStatus(CandidateStatus.PENDING_REVIEW.name());
        when(candidates.findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
                        USER_ID, "MERCARI", "PURCHASE", "tx-999"))
                .thenReturn(Optional.of(existingCandidate));

        RecordOutcomeResult result =
                repository.recordOutcomeInNewTransaction(
                        slice,
                        "ext-msg-1",
                        "fingerprint-123",
                        MessageOutcome.CANDIDATE_CREATED,
                        null,
                        createParsed());

        assertThat(result).isEqualTo(RecordOutcomeResult.RECORDED_DUPLICATE_EVENT);
        verify(mailCandidateEvents, never()).append(any());
        verify(items)
                .save(argThat(item -> MessageOutcome.EXISTING_PENDING.name().equals(item.getOutcome())));
        verify(messages, never()).save(any(MailImportMessageEntity.class));
        assertThat(existingMessage.getOutcome()).isEqualTo(MessageOutcome.CANDIDATE_CREATED.name());
    }

    @Test
    void unrelatedIntegrityViolationPropagatesWhenInsertThrows() {
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity runEntity = createRunEntity();
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(runEntity));
        when(items.existsByRunIdAndMessageFingerprint(RUN_ID, "fingerprint-123")).thenReturn(false);
        when(items.saveAndFlush(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(messages.findByUserIdAndMessageFingerprint(USER_ID, "fingerprint-123"))
                .thenReturn(Optional.empty());
        when(messages.save(any(MailImportMessageEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(candidates.insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any()))
                .thenThrow(new DataIntegrityViolationException("check constraint failed"));

        assertThatThrownBy(
                        () ->
                                repository.recordOutcomeInNewTransaction(
                                        slice,
                                        "ext-msg-1",
                                        "fingerprint-123",
                                        MessageOutcome.CANDIDATE_CREATED,
                                        null,
                                        createParsed()))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(mailCandidateEvents, never()).append(any());
    }

    @Test
    void nonCandidateOutcomeDoesNotEmitCandidateReadyEvent() {
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity runEntity = createRunEntity();
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(runEntity));
        when(items.existsByRunIdAndMessageFingerprint(RUN_ID, "fingerprint-123")).thenReturn(false);
        when(items.saveAndFlush(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(messages.findByUserIdAndMessageFingerprint(USER_ID, "fingerprint-123"))
                .thenReturn(Optional.empty());
        when(messages.save(any(MailImportMessageEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RecordOutcomeResult result =
                repository.recordOutcomeInNewTransaction(
                        slice,
                        "ext-msg-1",
                        "fingerprint-123",
                        MessageOutcome.UNSUPPORTED_MESSAGE_TYPE,
                        null,
                        null);

        assertThat(result).isEqualTo(RecordOutcomeResult.CREATED);
        verify(candidates, never())
                .insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any());
        verify(mailCandidateEvents, never()).append(any());
    }

    @Test
    void staleFenceDoesNotEmitCandidateReadyEvent() {
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity expiredRun = createRunEntity();
        expiredRun.setLeaseUntil(NOW.minusMinutes(1)); // Expired lease
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(expiredRun));

        RecordOutcomeResult result =
                repository.recordOutcomeInNewTransaction(
                        slice,
                        "ext-msg-1",
                        "fingerprint-123",
                        MessageOutcome.CANDIDATE_CREATED,
                        null,
                        createParsed());

        assertThat(result).isEqualTo(RecordOutcomeResult.STALE_FENCE);
        verify(candidates, never())
                .insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any());
        verify(mailCandidateEvents, never()).append(any());
    }

    @Test
    void findProcessedExternalMessageIdsReturnsImmutableSetFromRepository() {
        when(items.findProcessedExternalMessageIdsByRunIdAndUserId(RUN_ID, USER_ID))
                .thenReturn(java.util.Set.of("ext-1", "ext-2"));

        assertThat(repository.findProcessedExternalMessageIds(RUN_ID, USER_ID))
                .containsExactlyInAnyOrder("ext-1", "ext-2");
    }

    @Test
    void findReusableExternalMessagesMapsCandidateStatusesAndExcludesParseFailed() {
        MailImportMessageEntity confirmedMsg = new MailImportMessageEntity();
        confirmedMsg.setExternalMessageId("ext-confirmed");
        confirmedMsg.setMessageFingerprint("fp-confirmed");
        confirmedMsg.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());

        MailImportMessageEntity pendingMsg = new MailImportMessageEntity();
        pendingMsg.setExternalMessageId("ext-pending");
        pendingMsg.setMessageFingerprint("fp-pending");
        pendingMsg.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());

        MailImportMessageEntity deferredMsg = new MailImportMessageEntity();
        deferredMsg.setExternalMessageId("ext-deferred");
        deferredMsg.setMessageFingerprint("fp-deferred");
        deferredMsg.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());

        MailImportMessageEntity discardedMsg = new MailImportMessageEntity();
        discardedMsg.setExternalMessageId("ext-discarded");
        discardedMsg.setMessageFingerprint("fp-discarded");
        discardedMsg.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());

        MailImportMessageEntity unsupportedMsg = new MailImportMessageEntity();
        unsupportedMsg.setExternalMessageId("ext-unsupported");
        unsupportedMsg.setMessageFingerprint("fp-unsupported");
        unsupportedMsg.setOutcome(MessageOutcome.UNSUPPORTED_MESSAGE_TYPE.name());
        unsupportedMsg.setFailureCode("UNSUPPORTED_MESSAGE_TYPE");

        MailImportMessageEntity parseFailedMsg = new MailImportMessageEntity();
        parseFailedMsg.setExternalMessageId("ext-parse-failed");
        parseFailedMsg.setMessageFingerprint("fp-parse-failed");
        parseFailedMsg.setOutcome(MessageOutcome.PARSE_FAILED.name());
        parseFailedMsg.setFailureCode("PARSE_FAILED");

        MailImportMessageEntity purgedCandidateMsg = new MailImportMessageEntity();
        purgedCandidateMsg.setExternalMessageId("ext-purged-candidate");
        purgedCandidateMsg.setMessageFingerprint("fp-purged-candidate");
        purgedCandidateMsg.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());

        when(messages.findActiveByUserIdAndExternalMessageIdIn(any(), any(), any()))
                .thenReturn(
                        java.util.List.of(
                                confirmedMsg,
                                pendingMsg,
                                deferredMsg,
                                discardedMsg,
                                unsupportedMsg,
                                parseFailedMsg,
                                purgedCandidateMsg));

        MailImportCandidateEntity confirmedCand = new MailImportCandidateEntity();
        confirmedCand.setSourceMessageFingerprint("fp-confirmed");
        confirmedCand.setStatus(CandidateStatus.CONFIRMED.name());

        MailImportCandidateEntity pendingCand = new MailImportCandidateEntity();
        pendingCand.setSourceMessageFingerprint("fp-pending");
        pendingCand.setStatus(CandidateStatus.PENDING_REVIEW.name());

        MailImportCandidateEntity deferredCand = new MailImportCandidateEntity();
        deferredCand.setSourceMessageFingerprint("fp-deferred");
        deferredCand.setStatus(CandidateStatus.DEFERRED.name());

        MailImportCandidateEntity discardedCand = new MailImportCandidateEntity();
        discardedCand.setSourceMessageFingerprint("fp-discarded");
        discardedCand.setStatus(CandidateStatus.DISCARDED.name());

        when(candidates.findByUserIdAndSourceMessageFingerprintIn(any(), any()))
                .thenReturn(java.util.List.of(confirmedCand, pendingCand, deferredCand, discardedCand));

        var reusable =
                repository.findReusableExternalMessages(
                        USER_ID,
                        java.util.List.of(
                                "ext-confirmed",
                                "ext-pending",
                                "ext-deferred",
                                "ext-discarded",
                                "ext-unsupported",
                                "ext-parse-failed"),
                        NOW);

        assertThat(reusable).doesNotContainKeys("ext-parse-failed", "ext-purged-candidate");
        assertThat(reusable.get("ext-confirmed").outcome())
                .isEqualTo(MessageOutcome.DUPLICATE_CONFIRMED);
        assertThat(reusable.get("ext-pending").outcome()).isEqualTo(MessageOutcome.EXISTING_PENDING);
        assertThat(reusable.get("ext-deferred").outcome()).isEqualTo(MessageOutcome.EXISTING_DEFERRED);
        assertThat(reusable.get("ext-discarded").outcome())
                .isEqualTo(MessageOutcome.DISCARDED_RECENTLY);
        assertThat(reusable.get("ext-unsupported").outcome())
                .isEqualTo(MessageOutcome.UNSUPPORTED_MESSAGE_TYPE);
        assertThat(reusable.get("ext-unsupported").failureCode()).isEqualTo("UNSUPPORTED_MESSAGE_TYPE");
    }

    @Test
    void previouslyParseFailedMessageUpdatesOutcomeWhenReprocessedSuccessfully() {
        ClaimedRunSlice slice = createSlice();
        MailImportRunEntity runEntity = createRunEntity();
        when(runs.findForFence(RUN_ID)).thenReturn(Optional.of(runEntity));
        when(items.existsByRunIdAndMessageFingerprint(RUN_ID, "fingerprint-123")).thenReturn(false);
        when(items.saveAndFlush(any(MailImportRunItemEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        MailImportMessageEntity parseFailedMessage = new MailImportMessageEntity();
        parseFailedMessage.setId(UUID.randomUUID());
        parseFailedMessage.setOutcome(MessageOutcome.PARSE_FAILED.name());
        parseFailedMessage.setFailureCode("PARSE_FAILED");
        when(messages.findByUserIdAndMessageFingerprint(USER_ID, "fingerprint-123"))
                .thenReturn(Optional.of(parseFailedMessage));
        when(messages.save(any(MailImportMessageEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(candidates.insertOnConflictDoNothing(
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(int.class),
                        any(long.class),
                        any(),
                        any()))
                .thenReturn(1);
        when(uuidGenerator.generate()).thenReturn(EVENT_ID);

        RecordOutcomeResult result =
                repository.recordOutcomeInNewTransaction(
                        slice,
                        "ext-msg-1",
                        "fingerprint-123",
                        MessageOutcome.CANDIDATE_CREATED,
                        null,
                        createParsed());

        assertThat(result).isEqualTo(RecordOutcomeResult.CREATED);
        assertThat(parseFailedMessage.getOutcome()).isEqualTo(MessageOutcome.CANDIDATE_CREATED.name());
        assertThat(parseFailedMessage.getFailureCode()).isNull();
        verify(messages).save(parseFailedMessage);
    }

    @Test
    void completeAndAppendContinuationWithNullTokenAndQueuedStatusAppendsOutboxContinuation() {
        ClaimedRunSlice slice = createSlice();
        kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort outboxPort =
                org.mockito.Mockito.mock(
                        kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort.class);
        when(outboxPort.appendContinuationQueued(slice, NOW)).thenReturn(true);
        org.springframework.beans.factory.support.StaticListableBeanFactory beanFactory =
                new org.springframework.beans.factory.support.StaticListableBeanFactory();
        beanFactory.addBean("outboxPort", outboxPort);
        JpaMailRunRepository runRepository =
                new JpaMailRunRepository(
                        runs,
                        org.mockito.Mockito.mock(MailConnectionJpaRepository.class),
                        items,
                        beanFactory.getBeanProvider(
                                kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort.class),
                        transactionManager,
                        FIXED_CLOCK);
        when(runs.complete(
                        RUN_ID,
                        WORKER_ID,
                        1L,
                        null,
                        kakeibo.contexts.imports.mail.domain.run.RunStatus.QUEUED.name(),
                        NOW))
                .thenReturn(1);

        boolean completed =
                runRepository.completeAndAppendContinuationInNewTransaction(
                        slice, null, kakeibo.contexts.imports.mail.domain.run.RunStatus.QUEUED, NOW);

        assertThat(completed).isTrue();
        verify(outboxPort).appendContinuationQueued(slice, NOW);
    }

    private ClaimedRunSlice createSlice() {
        return new ClaimedRunSlice(
                RUN_ID,
                1,
                WORKER_ID,
                NOW.plusMinutes(5),
                USER_ID,
                UUID.randomUUID(),
                "alias-test",
                new ImportWindow(NOW.minusDays(14), NOW),
                null,
                0,
                500,
                NOW.plusDays(1),
                0,
                NOW);
    }

    private MailImportRunEntity createRunEntity() {
        MailImportRunEntity entity = new MailImportRunEntity();
        entity.setId(RUN_ID);
        entity.setUserId(USER_ID);
        entity.setLeaseOwner(WORKER_ID);
        entity.setLeaseGeneration(1);
        entity.setLeaseUntil(NOW.plusMinutes(5));
        return entity;
    }

    private Parsed createParsed() {
        return new Parsed(
                "MERCARI",
                "PURCHASE",
                "tx-999",
                new BigDecimal("2500"),
                Currency.getInstance("JPY"),
                NOW,
                LocalDate.of(2026, 8, 30),
                "Mercari Seller",
                "MERCARD",
                Map.of("cash", new BigDecimal("2500")),
                "Note",
                "posted");
    }
}
