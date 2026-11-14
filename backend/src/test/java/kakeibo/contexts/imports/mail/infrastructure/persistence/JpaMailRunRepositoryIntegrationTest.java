package kakeibo.contexts.imports.mail.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserEntity;
import kakeibo.contexts.identity.user.infrastructure.persistence.UserJpaRepository;
import kakeibo.contexts.imports.mail.application.MailRunCommandService;
import kakeibo.contexts.imports.mail.application.port.CandidatePage;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;
import kakeibo.contexts.imports.mail.application.port.RetentionCutoffs;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import kakeibo.contexts.imports.mail.infrastructure.messaging.MailImportEventOutboxAdapter;
import kakeibo.contexts.imports.mail.infrastructure.messaging.MailImportMessagingProperties;
import kakeibo.contexts.imports.mail.infrastructure.messaging.OutboxMailCandidateEvents;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.platform.messaging.outbox.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

/**
 * Exercises real PostgreSQL fencing, idempotency, cursor and retention contracts for Mail Import.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@ContextConfiguration(classes = KakeiboApplication.class)
@EntityScan(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@EnableJpaRepositories(basePackages = {"kakeibo.contexts", "kakeibo.platform.messaging.outbox"})
@Import({
    JpaMailRunRepository.class,
    JpaMailRunItemRepository.class,
    JpaMailCandidateRepository.class,
    JpaMailCandidateQueryRepository.class,
    MailImportEventOutboxAdapter.class,
    MailImportMessagingProperties.class,
    OutboxMailCandidateEvents.class,
    UuidGenerator.class,
    JpaMailRunRepositoryIntegrationTest.JsonConfiguration.class
})
class JpaMailRunRepositoryIntegrationTest {
    private static final OffsetDateTime NOW =
            OffsetDateTime.of(2026, 8, 9, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime WATCHDOG_NOW =
            OffsetDateTime.of(2040, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:18-alpine")
                    .withDatabaseName("kakeibo_mail_import")
                    .withUsername("kakeibo")
                    .withPassword("kakeibo");

    @Autowired private JpaMailRunRepository runStore;
    @Autowired private JpaMailRunItemRepository runItemStore;
    @Autowired private JpaMailCandidateRepository candidateStore;
    @Autowired private JpaMailCandidateQueryRepository candidateQueries;
    @Autowired private MailConnectionJpaRepository connections;
    @Autowired private MailRunJpaRepository runs;
    @Autowired private MailRunItemJpaRepository runItems;
    @Autowired private MailMessageJpaRepository messages;
    @Autowired private MailCandidateJpaRepository candidates;
    @Autowired private UserJpaRepository users;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MailRunCommandService runService;
    @Autowired private OutboxEventRepository outboxEvents;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManager entityManager;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void providerEventFirstInsertThenRecoveryCreatesOneCandidateAndDuplicateAudit() {
        UUID userId = createUser();
        ClaimedRunSlice firstSlice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        Parsed parsed = parsed("transaction-1", "memo");

        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                firstSlice,
                                "message-1",
                                fingerprint("a"),
                                MessageOutcome.CANDIDATE_CREATED,
                                null,
                                parsed))
                .isEqualTo(RecordOutcomeResult.CREATED);

        ClaimedRunSlice secondSlice =
                claim(createRun(userId, RunStatus.QUEUED, null), NOW.plusMinutes(1));
        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                secondSlice,
                                "message-2",
                                fingerprint("b"),
                                MessageOutcome.CANDIDATE_CREATED,
                                null,
                                parsed))
                .isEqualTo(RecordOutcomeResult.RECORDED_DUPLICATE_EVENT);

        assertThat(candidatesFor(userId)).hasSize(1);
        MailImportCandidateEntity savedCandidate = candidatesFor(userId).getFirst();
        assertThat(runItems.countByRunId(secondSlice.runId())).isEqualTo(1);
        assertThat(messages.findByUserIdAndMessageFingerprint(userId, fingerprint("a"))).isPresent();
        assertThat(messages.findByUserIdAndMessageFingerprint(userId, fingerprint("b"))).isPresent();
        assertThat(runItems.findAll())
                .extracting(MailImportRunItemEntity::getOutcome)
                .contains(MessageOutcome.EXISTING_PENDING.name());
        assertThat(
                        outboxEvents.findAll().stream()
                                .filter(event -> savedCandidate.getId().equals(event.getAggregateId())))
                .singleElement()
                .satisfies(
                        event -> {
                            assertThat(event.getRoutingKey()).isEqualTo("mail.candidate.ready.v1");
                            assertThat(event.getEventType()).isEqualTo("MailImportCandidateReady");
                            assertThat(event.getEventVersion()).isEqualTo(1);
                            assertThat(event.getUserId()).isEqualTo(userId);
                            assertThat(event.getStatus()).isEqualTo("PENDING");
                        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void unrelatedIntegrityViolationPropagatesEvenWhenMatchingProviderCandidateExists() {
        UUID userId = createUser();
        Parsed parsed = parsed("transaction-unrelated-violation", null);
        createCandidate(userId, parsed.transactionDate(), NOW, parsed.providerTransactionId());
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        String fingerprint = fingerprint("unrelated-violation");
        Parsed invalidCurrency =
                new Parsed(
                        parsed.provider(),
                        parsed.providerMessageType(),
                        parsed.providerTransactionId(),
                        parsed.amount(),
                        Currency.getInstance("USD"),
                        parsed.occurredAt(),
                        parsed.transactionDate(),
                        parsed.merchant(),
                        parsed.paymentMethod(),
                        parsed.fundingBreakdown(),
                        parsed.note(),
                        parsed.postingStatus());

        assertThatThrownBy(
                        () ->
                                runItemStore.recordOutcomeInNewTransaction(
                                        slice,
                                        "message-unrelated-violation",
                                        fingerprint,
                                        MessageOutcome.CANDIDATE_CREATED,
                                        null,
                                        invalidCurrency))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

        assertThat(runItems.countByRunId(slice.runId())).isZero();
        assertThat(messages.findByUserIdAndMessageFingerprint(userId, fingerprint)).isEmpty();
        assertThat(
                        runItems.findAll().stream()
                                .filter(item -> item.getRunId().equals(slice.runId()))
                                .map(MailImportRunItemEntity::getOutcome))
                .doesNotContain(MessageOutcome.EXISTING_PENDING.name());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void sameRunFingerprintIsIdempotentAndDoesNotDoubleCount() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);

        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                slice,
                                "message-1",
                                fingerprint("c"),
                                MessageOutcome.CANDIDATE_CREATED,
                                null,
                                parsed("transaction-2", null)))
                .isEqualTo(RecordOutcomeResult.CREATED);
        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                slice,
                                "message-1",
                                fingerprint("c"),
                                MessageOutcome.CANDIDATE_CREATED,
                                null,
                                parsed("transaction-2", null)))
                .isEqualTo(RecordOutcomeResult.DUPLICATE);

        assertThat(runItems.countByRunId(slice.runId())).isEqualTo(1);
        assertThat(messages.findByUserIdAndMessageFingerprint(userId, fingerprint("c"))).isPresent();
        assertThat(candidatesFor(userId)).hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void fullTupleCursorDoesNotSkipAfterEarlierCandidateMutation() {
        UUID userId = createUser();
        MailImportCandidateEntity first =
                createCandidate(userId, LocalDate.of(2026, 8, 3), NOW.plusHours(3), "first");
        MailImportCandidateEntity second =
                createCandidate(userId, LocalDate.of(2026, 8, 2), NOW.plusHours(2), "second");
        MailImportCandidateEntity third =
                createCandidate(userId, LocalDate.of(2026, 8, 1), NOW.plusHours(1), "third");
        CandidatePage page =
                candidateQueries.findPage(
                        userId, CandidateStatus.PENDING_REVIEW, null, 1, CandidateSort.TRANSACTION_DATE_DESC);
        first.setMerchant("first changed after cursor was issued");
        candidates.saveAndFlush(first);

        CandidatePage afterMutation =
                candidateQueries.findPage(
                        userId,
                        CandidateStatus.PENDING_REVIEW,
                        page.nextCursor(),
                        2,
                        CandidateSort.TRANSACTION_DATE_DESC);
        assertThat(afterMutation.items())
                .extracting(item -> item.id())
                .containsExactly(second.getId(), third.getId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void candidateReadQueriesNeverExposeAnotherUsersRecord() {
        UUID owner = createUser();
        UUID otherUser = createUser();
        MailImportCandidateEntity candidate =
                createCandidate(owner, LocalDate.of(2026, 8, 3), NOW.plusHours(3), "owned-candidate");

        assertThat(candidateQueries.findByUserId(owner, candidate.getId())).isPresent();
        assertThat(candidateQueries.findByUserId(otherUser, candidate.getId())).isEmpty();
        assertThat(
                        candidateQueries
                                .findPage(
                                        otherUser,
                                        CandidateStatus.PENDING_REVIEW,
                                        null,
                                        50,
                                        CandidateSort.TRANSACTION_DATE_DESC)
                                .items())
                .isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void purgeKeepsEveryRecordAtItsExactCutoff() {
        UUID userId = createUser();
        OffsetDateTime cutoff = NOW.minusDays(90);
        MailImportRunEntity run = createRun(userId, RunStatus.SUCCEEDED, null);
        run.setCreatedAt(cutoff);
        runs.saveAndFlush(run);
        MailImportMessageEntity message = createMessage(userId, fingerprint("d"));
        message.setAuditExpiresAt(cutoff);
        messages.saveAndFlush(message);
        MailImportCandidateEntity discarded =
                createCandidate(userId, LocalDate.of(2026, 1, 1), cutoff, "discarded");
        discarded.setStatus(CandidateStatus.DISCARDED.name());
        discarded.setDiscardedAt(cutoff);
        candidates.saveAndFlush(discarded);

        assertThat(
                        candidateStore.purgeBefore(new RetentionCutoffs(cutoff, cutoff, cutoff, cutoff)).runs())
                .isZero();
        assertThat(runs.findById(run.getId())).isPresent();
        assertThat(messages.findById(message.getId())).isPresent();
        assertThat(candidates.findById(discarded.getId())).isPresent();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void staleSliceAfterTakeoverWritesNothingWhileNewSliceSucceeds() {
        UUID userId = createUser();
        UUID runId = createRun(userId, RunStatus.QUEUED, null).getId();
        ClaimedRunSlice stale = claim(runs.findById(runId).orElseThrow(), NOW);
        ClaimedRunSlice current = claim(runs.findById(runId).orElseThrow(), NOW.plusMinutes(2));

        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                stale,
                                "stale",
                                fingerprint("e"),
                                MessageOutcome.CANDIDATE_CREATED,
                                null,
                                parsed("transaction-3", null)))
                .isEqualTo(RecordOutcomeResult.STALE_FENCE);
        assertThat(
                        runStore.completeAndAppendContinuationInNewTransaction(
                                stale, "stale-token", RunStatus.PARTIAL, NOW.plusMinutes(2)))
                .isFalse();
        assertThat(runItems.countByRunId(runId)).isZero();
        assertThat(messages.findByUserIdAndMessageFingerprint(userId, fingerprint("e"))).isEmpty();
        assertThat(candidatesFor(userId)).isEmpty();
        assertThat(runs.findById(runId).orElseThrow().getNextPageToken()).isNull();

        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                current,
                                "current",
                                fingerprint("f"),
                                MessageOutcome.CANDIDATE_CREATED,
                                null,
                                parsed("transaction-4", null)))
                .isEqualTo(RecordOutcomeResult.CREATED);
        assertThat(runItems.countByRunId(runId)).isEqualTo(1);
        assertThat(candidatesFor(userId)).hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void parsedRoundTripPreservesAllCandidateEvidence() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        Parsed parsed = parsed("transaction-5", "payment note");

        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                slice, "message", fingerprint("g"), MessageOutcome.CANDIDATE_CREATED, null, parsed))
                .isEqualTo(RecordOutcomeResult.CREATED);

        MailImportCandidateEntity candidate = candidates.findAll().getFirst();
        assertThat(candidate.getOccurredAt()).isEqualTo(parsed.occurredAt());
        assertThat(candidate.getPaymentMethod()).isEqualTo(parsed.paymentMethod());
        assertThat(
                        objectMapper.readTree(candidate.getFundingBreakdownJson()).get("cash").decimalValue())
                .isEqualByComparingTo("1200.50");
        assertThat(
                        objectMapper.readTree(candidate.getFundingBreakdownJson()).get("points").decimalValue())
                .isEqualByComparingTo("34.50");
        assertThat(candidate.getNote()).isEqualTo(parsed.note());
        assertThat(candidate.getPostingStatus()).isEqualTo(parsed.postingStatus());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void claimAllowsExpiredQueuedRunsButExcludesDeadlineExpiredRunningRuns() {
        UUID userId = createUser();
        MailImportRunEntity queued = createRun(userId, RunStatus.QUEUED, null);
        MailImportRunEntity expired = createRun(userId, RunStatus.RUNNING, NOW.minusMinutes(1));
        MailImportRunEntity retryable = createRun(userId, RunStatus.FAILED_RETRYABLE, null);
        MailImportRunEntity active = createRun(userId, RunStatus.RUNNING, NOW.plusMinutes(1));
        queued.setDeadlineAt(NOW);
        expired.setDeadlineAt(NOW);
        runs.saveAllAndFlush(List.of(queued, expired));

        assertThat(runStore.claimSlice(queued.getId(), UUID.randomUUID(), NOW, NOW.plusMinutes(1)))
                .isPresent();
        assertThat(runStore.claimSlice(expired.getId(), UUID.randomUUID(), NOW, NOW.plusMinutes(1)))
                .isEmpty();
        assertThat(runStore.claimSlice(retryable.getId(), UUID.randomUUID(), NOW, NOW.plusMinutes(1)))
                .isEmpty();
        assertThat(runStore.claimSlice(active.getId(), UUID.randomUUID(), NOW, NOW.plusMinutes(1)))
                .isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void thirdTransientAttemptIsTerminalAndClearsRetryAndLeaseState() {
        int outboxBefore = outboxEvents.findAll().size();
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);

        assertThat(
                        runStore.failRetryablyAndReleaseLeaseInNewTransaction(
                                slice, 3, NOW.plusSeconds(3), FailureClass.GMAIL_TRANSIENT))
                .isTrue();

        MailImportRunEntity persisted = runs.findById(slice.runId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.FAILED_PERMANENT.name());
        assertThat(persisted.getNextAttemptAt()).isNull();
        assertThat(persisted.getLeaseOwner()).isNull();
        assertThat(persisted.getLeaseUntil()).isNull();
        assertThat(outboxEvents.findAll()).hasSize(outboxBefore);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void retryDispatcherTransitionQueuesOnceAndAppendsOneDurableEvent() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        assertThat(
                        runStore.failRetryablyAndReleaseLeaseInNewTransaction(
                                slice, 1, NOW, FailureClass.GMAIL_TRANSIENT))
                .isTrue();

        assertThat(runStore.claimEligibleRetryAndAppendInNewTransaction(slice.runId(), NOW))
                .isPresent();
        assertThat(runStore.claimEligibleRetryAndAppendInNewTransaction(slice.runId(), NOW)).isEmpty();

        MailImportRunEntity persisted = runs.findById(slice.runId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.QUEUED.name());
        assertThat(persisted.getNextAttemptAt()).isNull();
        assertThat(
                        outboxEvents.findAll().stream()
                                .filter(event -> event.getAggregateId().equals(slice.runId())))
                .hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentRetryDispatchersMayScanSameCandidateButOnlyOneQueuesAndAppends() throws Exception {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        assertThat(
                        runStore.failRetryablyAndReleaseLeaseInNewTransaction(
                                slice, 1, NOW, FailureClass.GMAIL_TRANSIENT))
                .isTrue();
        java.util.concurrent.CyclicBarrier scanned = new java.util.concurrent.CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> dispatch =
                    () -> {
                        List<MailImportRunEntity> candidates =
                                runs.findRetryEligibleForUpdate(
                                        NOW, org.springframework.data.domain.PageRequest.of(0, 100));
                        scanned.await();
                        return candidates.stream()
                                .filter(run -> run.getId().equals(slice.runId()))
                                .map(run -> runStore.claimEligibleRetryAndAppendInNewTransaction(run.getId(), NOW))
                                .anyMatch(Optional::isPresent);
                    };
            Future<Boolean> first = executor.submit(dispatch);
            Future<Boolean> second = executor.submit(dispatch);

            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }

        assertThat(runs.findById(slice.runId()).orElseThrow().getStatus())
                .isEqualTo(RunStatus.QUEUED.name());
        assertThat(
                        outboxEvents.findAll().stream()
                                .filter(event -> event.getAggregateId().equals(slice.runId())))
                .hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void renewLeaseRejectsTheExactExpiryBoundaryInPostgres() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        OffsetDateTime expiry = NOW.plusMinutes(1);

        assertThat(runStore.renewLeaseInNewTransaction(slice, expiry, expiry.plusSeconds(75)))
                .isFalse();

        entityManager.clear();
        MailImportRunEntity persisted = runs.findById(slice.runId()).orElseThrow();
        assertThat(persisted.getLeaseOwner()).isEqualTo(slice.leaseOwner());
        assertThat(persisted.getLeaseGeneration()).isEqualTo(slice.leaseGeneration());
        assertThat(persisted.getLeaseUntil()).isEqualTo(expiry);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void continuationCompletionRollsBackWhenOutboxProviderIsMissing() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);

        assertThatThrownBy(
                        () ->
                                runStoreWithOutbox(null)
                                        .completeAndAppendContinuationInNewTransaction(
                                                slice, "page-2", RunStatus.PARTIAL, NOW.plusSeconds(1)))
                .isInstanceOf(RuntimeException.class);

        assertRunStayedRunningWithoutOutbox(slice.runId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void continuationCompletionRollsBackWhenOutboxAppendThrows() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);

        assertThatThrownBy(
                        () ->
                                runStoreWithOutbox(throwingOutbox())
                                        .completeAndAppendContinuationInNewTransaction(
                                                slice, "page-2", RunStatus.PARTIAL, NOW.plusSeconds(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("outbox unavailable");

        assertRunStayedRunningWithoutOutbox(slice.runId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void retryPromotionRollsBackWhenOutboxProviderIsMissing() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        assertThat(
                        runStore.failRetryablyAndReleaseLeaseInNewTransaction(
                                slice, 1, NOW, FailureClass.GMAIL_TRANSIENT))
                .isTrue();

        assertThatThrownBy(
                        () ->
                                runStoreWithOutbox(null)
                                        .claimEligibleRetryAndAppendInNewTransaction(slice.runId(), NOW))
                .isInstanceOf(RuntimeException.class);

        assertRetryStayedEligibleWithoutOutbox(slice.runId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void retryPromotionRollsBackWhenOutboxAppendThrows() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        assertThat(
                        runStore.failRetryablyAndReleaseLeaseInNewTransaction(
                                slice, 1, NOW, FailureClass.GMAIL_TRANSIENT))
                .isTrue();

        assertThatThrownBy(
                        () ->
                                runStoreWithOutbox(throwingOutbox())
                                        .claimEligibleRetryAndAppendInNewTransaction(slice.runId(), NOW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("outbox unavailable");

        assertRetryStayedEligibleWithoutOutbox(slice.runId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void continuationCompletionCommitsThePageTokenAndExactlyOneOutboxEventTogether() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);

        assertThat(
                        runStore.completeAndAppendContinuationInNewTransaction(
                                slice, "page-2", RunStatus.PARTIAL, NOW.plusSeconds(1)))
                .isTrue();

        entityManager.clear();
        MailImportRunEntity persisted = runs.findById(slice.runId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.QUEUED.name());
        assertThat(persisted.getNextPageToken()).isEqualTo("page-2");
        assertThat(
                        outboxEvents.findAll().stream()
                                .filter(event -> event.getAggregateId().equals(slice.runId())))
                .hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void initialPagePartialContinuationWithNullTokenCommitsQueuedAndReturnsProcessedExternalIds() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);
        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                slice,
                                "gmail-msg-1",
                                fingerprint("p1"),
                                MessageOutcome.CANDIDATE_CREATED,
                                null,
                                parsed("txn-p1", null)))
                .isEqualTo(RecordOutcomeResult.CREATED);
        assertThat(
                        runItemStore.recordOutcomeInNewTransaction(
                                slice,
                                "gmail-msg-2",
                                fingerprint("p2"),
                                MessageOutcome.ROUTING_FAILED,
                                "ROUTING_FAILED",
                                null))
                .isEqualTo(RecordOutcomeResult.CREATED);

        assertThat(runItemStore.findProcessedExternalMessageIds(slice.runId(), userId))
                .containsExactlyInAnyOrder("gmail-msg-1", "gmail-msg-2");
        assertThat(
                        runStore.completeAndAppendContinuationInNewTransaction(
                                slice, null, RunStatus.QUEUED, NOW.plusSeconds(45)))
                .isTrue();

        entityManager.clear();
        MailImportRunEntity persisted = runs.findById(slice.runId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.QUEUED.name());
        assertThat(persisted.getNextPageToken()).isNull();
        assertThat(
                        outboxEvents.findAll().stream()
                                .filter(event -> event.getAggregateId().equals(slice.runId())))
                .hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void terminalPartialWithNoContinuationTokenDoesNotAppendAnOutboxEvent() {
        UUID userId = createUser();
        ClaimedRunSlice slice = claim(createRun(userId, RunStatus.QUEUED, null), NOW);

        assertThat(
                        runStore.completeAndAppendContinuationInNewTransaction(
                                slice, null, RunStatus.PARTIAL, NOW.plusSeconds(1)))
                .isTrue();

        entityManager.clear();
        MailImportRunEntity persisted = runs.findById(slice.runId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.PARTIAL.name());
        assertThat(persisted.getNextPageToken()).isNull();
        assertThat(
                        outboxEvents.findAll().stream()
                                .filter(event -> event.getAggregateId().equals(slice.runId())))
                .isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void expiredQueuedContinuationIsClaimedThenTerminalizedWithoutANewOutboxEvent() {
        UUID userId = createUser();
        MailImportRunEntity run = createRun(userId, RunStatus.QUEUED, null);
        run.setDeadlineAt(NOW);
        run.setNextPageToken("resume-page");
        runs.saveAndFlush(run);
        int outboxBefore = outboxEvents.findAll().size();

        ClaimedRunSlice slice = claim(run, NOW);

        assertThat(
                        runStore.completeAndAppendContinuationInNewTransaction(
                                slice, null, RunStatus.PARTIAL, NOW))
                .isTrue();

        entityManager.clear();
        MailImportRunEntity persisted = runs.findById(run.getId()).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.PARTIAL.name());
        assertThat(persisted.getNextPageToken()).isNull();
        assertThat(runs.findActiveByConnectionId(run.getConnectionId())).isEmpty();
        assertThat(outboxEvents.findAll()).hasSize(outboxBefore);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void persistedFiveHundredMessageCapAllowsTheFiveHundredthAndBlocksTheNextSlice() {
        UUID userId = createUser();
        MailImportRunEntity run = createRun(userId, RunStatus.QUEUED, null);
        seedRunItems(run.getId(), 499);

        ClaimedRunSlice fourHundredNinetyNinth = claim(run, NOW);
        assertThat(fourHundredNinetyNinth.processedMessageCount()).isEqualTo(499);
        assertThat(fourHundredNinetyNinth.remainingMessageBudget()).isEqualTo(1);

        seedRunItems(run.getId(), 1);
        MailImportRunEntity queuedAgain = runs.findById(run.getId()).orElseThrow();
        queuedAgain.setStatus(RunStatus.QUEUED.name());
        queuedAgain.setLeaseOwner(null);
        queuedAgain.setLeaseUntil(null);
        runs.saveAndFlush(queuedAgain);

        ClaimedRunSlice capped = claim(queuedAgain, NOW.plusMinutes(2));
        assertThat(capped.processedMessageCount()).isEqualTo(500);
        assertThat(capped.remainingMessageBudget()).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void watchdogTerminalizesOverdueQueuedRunsAndTimesOutOnlyOverdueRunningRuns() {
        java.util.concurrent.atomic.AtomicReference<UUID> expiredLeaseRunId =
                new java.util.concurrent.atomic.AtomicReference<>();
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        ignored -> {
                            runs.terminalizeOverdueRuns(WATCHDOG_NOW.minusSeconds(1));
                            UUID userId = createUser();
                            MailImportRunEntity expiredLeaseBeforeDeadline =
                                    createRun(userId, RunStatus.RUNNING, WATCHDOG_NOW.minusSeconds(1));
                            expiredLeaseBeforeDeadline.setDeadlineAt(WATCHDOG_NOW.plusDays(1));
                            runs.saveAndFlush(expiredLeaseBeforeDeadline);
                            expiredLeaseRunId.set(expiredLeaseBeforeDeadline.getId());
                            MailImportRunEntity deadlineExceeded =
                                    createRun(userId, RunStatus.RUNNING, WATCHDOG_NOW.plusSeconds(1));
                            deadlineExceeded.setDeadlineAt(WATCHDOG_NOW);
                            runs.saveAndFlush(deadlineExceeded);
                            MailImportRunEntity overdueQueued = createRun(userId, RunStatus.QUEUED, null);
                            overdueQueued.setDeadlineAt(WATCHDOG_NOW);
                            overdueQueued.setNextPageToken("orphaned-continuation");
                            runs.saveAndFlush(overdueQueued);
                            MailImportRunEntity futureQueued = createRun(userId, RunStatus.QUEUED, null);
                            futureQueued.setDeadlineAt(WATCHDOG_NOW.plusDays(1));
                            runs.saveAndFlush(futureQueued);
                            MailImportRunEntity retryable = createRun(userId, RunStatus.FAILED_RETRYABLE, null);
                            retryable.setDeadlineAt(WATCHDOG_NOW.plusDays(1));
                            runs.saveAndFlush(retryable);
                            MailImportRunEntity terminal = createRun(userId, RunStatus.SUCCEEDED, null);
                            terminal.setDeadlineAt(WATCHDOG_NOW.minusSeconds(1));
                            runs.saveAndFlush(terminal);
                            int outboxBefore = outboxEvents.findAll().size();

                            assertThat(runs.terminalizeOverdueRuns(WATCHDOG_NOW)).isEqualTo(2);
                            entityManager.clear();

                            assertThat(
                                            runs.findById(expiredLeaseBeforeDeadline.getId()).orElseThrow().getStatus())
                                    .isEqualTo(RunStatus.RUNNING.name());
                            assertThat(runs.findById(deadlineExceeded.getId()).orElseThrow().getStatus())
                                    .isEqualTo(RunStatus.TIMED_OUT.name());
                            MailImportRunEntity terminalQueued =
                                    runs.findById(overdueQueued.getId()).orElseThrow();
                            assertThat(terminalQueued.getStatus()).isEqualTo(RunStatus.PARTIAL.name());
                            assertThat(terminalQueued.getNextPageToken()).isNull();
                            assertThat(terminalQueued.getLeaseOwner()).isNull();
                            assertThat(terminalQueued.getLeaseUntil()).isNull();
                            assertThat(runs.findActiveByConnectionId(overdueQueued.getConnectionId())).isEmpty();
                            assertThat(runs.findById(futureQueued.getId()).orElseThrow().getStatus())
                                    .isEqualTo(RunStatus.QUEUED.name());
                            assertThat(runs.findById(retryable.getId()).orElseThrow().getStatus())
                                    .isEqualTo(RunStatus.FAILED_RETRYABLE.name());
                            assertThat(runs.findById(terminal.getId()).orElseThrow().getStatus())
                                    .isEqualTo(RunStatus.SUCCEEDED.name());
                            assertThat(outboxEvents.findAll()).hasSize(outboxBefore);
                        });
        assertThat(
                        runStore.claimSlice(
                                expiredLeaseRunId.get(),
                                UUID.randomUUID(),
                                WATCHDOG_NOW,
                                WATCHDOG_NOW.plusMinutes(1)))
                .isPresent();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentCreateReusesOneRunAndAppendsOneInitialOutboxEvent() throws Exception {
        UUID userId = createUser();
        createReadyConnection(userId);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<MailRunCommandService.CreateRunResult> create =
                    () -> runService.createOrReuseRun(userId, MailImportRange.TWO_WEEKS);
            Future<MailRunCommandService.CreateRunResult> first = executor.submit(create);
            Future<MailRunCommandService.CreateRunResult> second = executor.submit(create);

            assertThat(first.get().runId()).isEqualTo(second.get().runId());
        }

        assertThat(runs.findAll().stream().filter(run -> run.getUserId().equals(userId))).hasSize(1);
        assertThat(outboxEvents.findAll().stream().filter(event -> event.getUserId().equals(userId)))
                .hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rejectsRunCreationUntilConnectionSetupIsReady() {
        for (String status : List.of("ADDRESS_ISSUED", "VERIFICATION_READY", "VERIFICATION_OPENED")) {
            UUID userId = createUser();
            createConnection(userId, status);

            assertThatThrownBy(() -> runService.createOrReuseRun(userId, MailImportRange.TWO_WEEKS))
                    .isInstanceOf(
                            kakeibo.contexts.imports.mail.application.MailImportConnectionNotReadyException
                                    .class);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void acceptsRunCreationForSetupReadyConnection() {
        UUID userId = createUser();
        createConnection(userId, "SETUP_READY");

        assertThat(runService.createOrReuseRun(userId, MailImportRange.TWO_WEEKS).reused()).isFalse();
    }

    @Test
    void migratesExactlyTheSixMailImportTablesWithOperationalIndexes() throws Exception {
        try (Connection connection = POSTGRES.createConnection("")) {
            assertThat(mailImportTables(connection))
                    .containsExactlyInAnyOrder(
                            "mail_import_connections",
                            "mail_import_verification_sessions",
                            "mail_import_runs",
                            "mail_import_messages",
                            "mail_import_run_items",
                            "mail_import_candidates");
            assertThat(indexExists(connection, "uq_mail_import_connection_current_user")).isTrue();
            assertThat(indexExists(connection, "uq_mail_import_active_run")).isTrue();
            assertThat(indexExists(connection, "ix_mail_import_candidate_cursor")).isTrue();
            assertThat(rangeCheckAllowsOnlySupportedRanges(connection)).isTrue();
            assertThat(foreignKeyDeleteRule(connection, "mail_import_runs", "user_id"))
                    .isEqualTo((short) DatabaseMetaData.importedKeyCascade);
            assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "user_id"))
                    .isEqualTo((short) DatabaseMetaData.importedKeyCascade);
            assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "source_message_id"))
                    .isEqualTo((short) DatabaseMetaData.importedKeySetNull);
            assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "account_id"))
                    .isEqualTo((short) DatabaseMetaData.importedKeySetNull);
            assertThat(foreignKeyDeleteRule(connection, "mail_import_candidates", "category_id"))
                    .isEqualTo((short) DatabaseMetaData.importedKeySetNull);
        }
    }

    private UUID createUser() {
        UserEntity user = new UserEntity();
        user.setEmail(UUID.randomUUID() + "@example.com");
        user.setName("Mail test");
        user.setPasswordHash("hash");
        user.setRole("USER");
        user.setBaseCurrency("JPY");
        user.setCreatedAt(NOW);
        user.setUpdatedAt(NOW);
        return users.saveAndFlush(user).getId();
    }

    private MailImportRunEntity createRun(UUID userId, RunStatus status, OffsetDateTime leaseUntil) {
        MailImportConnectionEntity connection = new MailImportConnectionEntity();
        connection.setId(UUID.randomUUID());
        connection.setUserId(userId);
        connection.setImportId(importId());
        connection.setStatus("DISABLED");
        connection.setCreatedAt(NOW);
        connections.saveAndFlush(connection);
        MailImportRunEntity run = new MailImportRunEntity();
        run.setId(UUID.randomUUID());
        run.setConnectionId(connection.getId());
        run.setUserId(userId);
        run.setRange("2w");
        run.setStatus(status.name());
        run.setReceivedAfter(NOW.minusDays(14));
        run.setReceivedBefore(NOW.minusDays(1));
        run.setAttemptCount(0);
        run.setLeaseOwner(leaseUntil == null ? null : UUID.randomUUID());
        run.setLeaseUntil(leaseUntil);
        run.setLeaseGeneration(0);
        run.setDeadlineAt(NOW.plusDays(1));
        run.setCreatedAt(NOW);
        run.setUpdatedAt(NOW);
        return runs.saveAndFlush(run);
    }

    private void createReadyConnection(UUID userId) {
        createConnection(userId, "ACTIVE");
    }

    private void createConnection(UUID userId, String status) {
        MailImportConnectionEntity connection = new MailImportConnectionEntity();
        connection.setId(UUID.randomUUID());
        connection.setUserId(userId);
        connection.setImportId(importId());
        connection.setStatus(status);
        connection.setCreatedAt(NOW);
        connections.saveAndFlush(connection);
    }

    private ClaimedRunSlice claim(MailImportRunEntity run, OffsetDateTime now) {
        return runStore
                .claimSlice(run.getId(), UUID.randomUUID(), now, now.plusMinutes(1))
                .orElseThrow();
    }

    private MailImportCandidateEntity createCandidate(
            UUID userId, LocalDate date, OffsetDateTime createdAt, String transactionId) {
        MailImportCandidateEntity candidate = new MailImportCandidateEntity();
        candidate.setId(UUID.randomUUID());
        candidate.setUserId(userId);
        candidate.setSourceMessageFingerprint(fingerprint(transactionId));
        candidate.setProvider("MERCARI");
        candidate.setProviderMessageType("PURCHASE");
        candidate.setProviderTransactionId(transactionId);
        candidate.setAmount(new BigDecimal("1234.00"));
        candidate.setCurrency("JPY");
        candidate.setOccurredAt(createdAt);
        candidate.setTransactionDate(date);
        candidate.setMerchant("Merchant");
        candidate.setFundingBreakdownJson("{}");
        candidate.setPostingStatus("posted");
        candidate.setStatus(CandidateStatus.PENDING_REVIEW.name());
        candidate.setConfirmationGeneration(1);
        candidate.setCreatedAt(createdAt);
        candidate.setUpdatedAt(createdAt);
        return candidates.saveAndFlush(candidate);
    }

    private MailImportMessageEntity createMessage(UUID userId, String fingerprint) {
        MailImportMessageEntity message = new MailImportMessageEntity();
        message.setId(UUID.randomUUID());
        message.setUserId(userId);
        message.setExternalMessageId("message-" + fingerprint);
        message.setMessageFingerprint(fingerprint);
        message.setInternalDate(NOW);
        message.setNormalizedRecipientsJson("[]");
        message.setAuthenticationEvidenceJson("{}");
        message.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());
        message.setAuditExpiresAt(NOW);
        message.setCreatedAt(NOW);
        return messages.saveAndFlush(message);
    }

    private void seedRunItems(UUID runId, int count) {
        java.util.ArrayList<MailImportRunItemEntity> seeded = new java.util.ArrayList<>();
        long firstIndex = runItems.countByRunId(runId);
        for (int index = 0; index < count; index++) {
            MailImportRunItemEntity item = new MailImportRunItemEntity();
            item.setId(UUID.randomUUID());
            item.setRunId(runId);
            item.setMessageFingerprint(String.format("%064x", firstIndex + index));
            item.setOutcome(MessageOutcome.CANDIDATE_CREATED.name());
            item.setCreatedAt(NOW);
            seeded.add(item);
        }
        runItems.saveAllAndFlush(seeded);
    }

    private static Parsed parsed(String transactionId, String note) {
        return new Parsed(
                "MERCARI",
                "PURCHASE",
                transactionId,
                new BigDecimal("1234.50"),
                Currency.getInstance("JPY"),
                NOW.minusHours(3),
                LocalDate.of(2026, 8, 8),
                "Mercari Store",
                "MERCARD",
                Map.of("cash", new BigDecimal("1200.50"), "points", new BigDecimal("34.50")),
                note,
                "pending");
    }

    private static String fingerprint(String seed) {
        return (seed.repeat(64)).substring(0, 64);
    }

    private List<MailImportCandidateEntity> candidatesFor(UUID userId) {
        return candidates.findAll().stream()
                .filter(candidate -> candidate.getUserId().equals(userId))
                .toList();
    }

    private static String importId() {
        return ("A"
                        + UUID.randomUUID()
                                .toString()
                                .replace("-", "")
                                .toUpperCase(Locale.ROOT)
                                .replaceAll("[0189]", "B"))
                .substring(0, 20);
    }

    private JpaMailRunRepository runStoreWithOutbox(
            kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort configuredOutbox) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (configuredOutbox != null) factory.addBean("testOutbox", configuredOutbox);
        return new JpaMailRunRepository(
                runs,
                connections,
                runItems,
                factory.getBeanProvider(
                        kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort.class),
                transactionManager);
    }

    private static kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort
            throwingOutbox() {
        return new kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort() {
            @Override
            public void appendInitialRunQueued(UUID runId, UUID userId, OffsetDateTime occurredAt) {
                throw new IllegalStateException("outbox unavailable");
            }

            @Override
            public boolean appendContinuationQueued(ClaimedRunSlice slice, OffsetDateTime occurredAt) {
                throw new IllegalStateException("outbox unavailable");
            }
        };
    }

    private void assertRunStayedRunningWithoutOutbox(UUID runId) {
        entityManager.clear();
        MailImportRunEntity persisted = runs.findById(runId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.RUNNING.name());
        assertThat(persisted.getNextPageToken()).isNull();
        assertThat(outboxEvents.findAll()).noneMatch(event -> event.getAggregateId().equals(runId));
    }

    private void assertRetryStayedEligibleWithoutOutbox(UUID runId) {
        entityManager.clear();
        MailImportRunEntity persisted = runs.findById(runId).orElseThrow();
        assertThat(persisted.getStatus()).isEqualTo(RunStatus.FAILED_RETRYABLE.name());
        assertThat(persisted.getNextAttemptAt()).isEqualTo(NOW);
        assertThat(persisted.getFailureClass()).isEqualTo(FailureClass.GMAIL_TRANSIENT.name());
        assertThat(outboxEvents.findAll()).noneMatch(event -> event.getAggregateId().equals(runId));
    }

    private static List<String> mailImportTables(Connection connection) throws Exception {
        try (ResultSet result =
                connection
                        .getMetaData()
                        .getTables(null, "public", "mail_import_%", new String[] {"TABLE"})) {
            java.util.ArrayList<String> names = new java.util.ArrayList<>();
            while (result.next()) names.add(result.getString("TABLE_NAME"));
            return names;
        }
    }

    private static boolean indexExists(Connection connection, String indexName) throws Exception {
        try (var statement = connection.createStatement();
                ResultSet result =
                        statement.executeQuery(
                                "SELECT EXISTS (SELECT 1 FROM pg_indexes WHERE indexname = '" + indexName + "')")) {
            result.next();
            return result.getBoolean(1);
        }
    }

    private static boolean rangeCheckAllowsOnlySupportedRanges(Connection connection)
            throws Exception {
        try (var statement = connection.createStatement();
                ResultSet result =
                        statement.executeQuery(
                                "SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                                        + "WHERE conrelid = 'mail_import_runs'::regclass AND contype = 'c' "
                                        + "AND pg_get_constraintdef(oid) LIKE '%range%'")) {
            while (result.next()) {
                String definition = result.getString(1);
                if (definition.contains("2w") && definition.contains("1m") && definition.contains("3m"))
                    return !definition.contains("2m");
            }
            return false;
        }
    }

    private static short foreignKeyDeleteRule(Connection connection, String table, String column)
            throws Exception {
        try (ResultSet result = connection.getMetaData().getImportedKeys(null, "public", table)) {
            while (result.next())
                if (column.equals(result.getString("FKCOLUMN_NAME"))) return result.getShort("DELETE_RULE");
        }
        throw new AssertionError("Missing foreign key for " + table + "." + column);
    }

    @TestConfiguration
    static class JsonConfiguration {
        @Bean
        Clock testClock() {
            return Clock.fixed(NOW.toInstant(), ZoneOffset.UTC);
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        MailRunCommandService mailImportRunService(
                kakeibo.contexts.imports.mail.application.MailRunRepository store,
                kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort outbox,
                Clock clock) {
            return new MailRunCommandService(store, outbox, clock);
        }
    }
}
