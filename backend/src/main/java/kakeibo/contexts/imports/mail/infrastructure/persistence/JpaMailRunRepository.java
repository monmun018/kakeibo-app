package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailImportConnectionNotReadyException;
import kakeibo.contexts.imports.mail.application.MailRunRepository;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import kakeibo.contexts.imports.mail.domain.run.MailImportRun;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Persists run creation and fenced run mutations through one aggregate repository. */
@Component
public class JpaMailRunRepository implements MailRunRepository {
    private static final int RUN_MESSAGE_CAP = 500;
    private final MailRunJpaRepository runs;
    private final MailConnectionJpaRepository connections;
    private final MailRunItemJpaRepository runItems;
    private final ObjectProvider<MailImportOutboxPort> outbox;
    private final Clock clock;
    private final TransactionTemplate requiresNew;

    /**
     * Creates the aggregate repository with fenced transaction, outbox and default system clock
     * support.
     */
    public JpaMailRunRepository(
            MailRunJpaRepository runs,
            MailConnectionJpaRepository connections,
            MailRunItemJpaRepository runItems,
            ObjectProvider<MailImportOutboxPort> outbox,
            PlatformTransactionManager transactionManager) {
        this(runs, connections, runItems, outbox, transactionManager, Clock.systemUTC());
    }

    /** Creates the aggregate repository with configurable clock for deterministic test control. */
    @Autowired
    public JpaMailRunRepository(
            MailRunJpaRepository runs,
            MailConnectionJpaRepository connections,
            MailRunItemJpaRepository runItems,
            ObjectProvider<MailImportOutboxPort> outbox,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.runs = runs;
        this.connections = connections;
        this.runItems = runItems;
        this.outbox = outbox;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Optional<UUID> findActiveRunId(UUID userId) {
        return connections
                .findFirstLockedByUserIdAndStatusIn(userId, java.util.List.of("SETUP_READY", "ACTIVE"))
                .flatMap(
                        connection ->
                                runs.findActiveByConnectionId(connection.getId()).stream()
                                        .findFirst()
                                        .map(MailImportRunEntity::getId));
    }

    @Override
    public UUID createQueuedRun(UUID userId, MailImportRange range, OffsetDateTime now) {
        MailImportConnectionEntity connection =
                connections
                        .findFirstLockedByUserIdAndStatusIn(userId, java.util.List.of("SETUP_READY", "ACTIVE"))
                        .orElseThrow(MailImportConnectionNotReadyException::new);
        MailImportRunEntity run = new MailImportRunEntity();
        run.setId(UuidGenerator.nextUuid());
        run.setConnectionId(connection.getId());
        run.setUserId(userId);
        run.setRange(range.wireValue());
        run.setStatus(RunStatus.QUEUED.name());
        run.setReceivedAfter(range.windowAt(now).receivedAfter());
        run.setReceivedBefore(now);
        run.setAttemptCount(0);
        run.setFailureClass("NONE");
        run.setLeaseGeneration(0);
        run.setDeadlineAt(now.plusMinutes(10));
        run.setCreatedAt(now);
        run.setUpdatedAt(now);
        runs.save(run);
        return run.getId();
    }

    @Override
    public Optional<ClaimedRunSlice> claimSlice(
            UUID runId, UUID workerId, OffsetDateTime now, OffsetDateTime leaseUntil) {
        return requiresNew.execute(ignored -> claim(runId, workerId, now, leaseUntil));
    }

    /** Claims a row and captures immutable slice inputs while the claim transaction is still open. */
    private Optional<ClaimedRunSlice> claim(
            UUID runId, UUID workerId, OffsetDateTime now, OffsetDateTime leaseUntil) {
        if (runs.claim(runId, workerId, now, leaseUntil) != 1) return Optional.empty();
        MailImportRunEntity run = runs.findById(runId).orElseThrow();
        String alias = connections.findById(run.getConnectionId()).orElseThrow().getImportId();
        long processed = runItems.countByRunId(runId);
        return Optional.of(
                new ClaimedRunSlice(
                        runId,
                        run.getLeaseGeneration(),
                        workerId,
                        run.getDeadlineAt().isBefore(now.plusSeconds(60))
                                ? run.getDeadlineAt()
                                : now.plusSeconds(60),
                        run.getUserId(),
                        run.getConnectionId(),
                        alias,
                        new ImportWindow(run.getReceivedAfter(), run.getReceivedBefore()),
                        run.getNextPageToken(),
                        Math.toIntExact(processed),
                        Math.max(0, RUN_MESSAGE_CAP - Math.toIntExact(processed)),
                        run.getDeadlineAt(),
                        run.getAttemptCount(),
                        now));
    }

    @Override
    public boolean failRetryablyAndReleaseLeaseInNewTransaction(
            ClaimedRunSlice slice,
            int attemptCount,
            OffsetDateTime nextAttemptAt,
            FailureClass failureClass) {
        return Boolean.TRUE.equals(
                requiresNew.execute(ignored -> fail(slice, attemptCount, nextAttemptAt, failureClass)));
    }

    /** Applies retry or terminal failure only when the current worker still owns the fence. */
    private boolean fail(
            ClaimedRunSlice slice,
            int attemptCount,
            OffsetDateTime nextAttemptAt,
            FailureClass failureClass) {
        return runs.findForFence(slice.runId())
                .filter(run -> owns(run, slice))
                .map(
                        run -> {
                            boolean terminal = failureClass == FailureClass.GMAIL_PERMANENT || attemptCount >= 3;
                            run.setStatus(
                                    (terminal ? RunStatus.FAILED_PERMANENT : RunStatus.FAILED_RETRYABLE).name());
                            run.setAttemptCount(attemptCount);
                            run.setNextAttemptAt(terminal ? null : nextAttemptAt);
                            run.setFailureClass(failureClass.name());
                            run.setLeaseOwner(null);
                            run.setLeaseUntil(null);
                            run.setUpdatedAt(OffsetDateTime.now(clock));
                            return true;
                        })
                .orElse(false);
    }

    @Override
    public boolean completeAndAppendContinuationInNewTransaction(
            ClaimedRunSlice slice, String nextPageToken, RunStatus status, OffsetDateTime now) {
        return Boolean.TRUE.equals(
                requiresNew.execute(ignored -> complete(slice, nextPageToken, status, now)));
    }

    /** Releases one owned slice and durably queues its continuation in the same transaction. */
    private boolean complete(
            ClaimedRunSlice slice, String nextPageToken, RunStatus status, OffsetDateTime now) {
        // Step 1: Determine whether this slice completion requires queuing a continuation slice
        boolean continuationRequired = nextPageToken != null || status == RunStatus.QUEUED;
        RunStatus persistedStatus = continuationRequired ? RunStatus.QUEUED : status;

        // Step 2: Release the active lease fence and persist the updated run status
        if (runs.complete(
                        slice.runId(),
                        slice.leaseOwner(),
                        slice.leaseGeneration(),
                        nextPageToken,
                        persistedStatus.name(),
                        now)
                != 1) return false;

        // Step 3: Append the continuation outbox event atomically when more work remains
        if (continuationRequired) {
            if (!outbox.getObject().appendContinuationQueued(slice, now))
                throw new IllegalStateException("Unable to append mail import continuation");
        }
        return true;
    }

    @Override
    public Optional<MailImportRun> claimEligibleRetryAndAppendInNewTransaction(
            UUID runId, OffsetDateTime now) {
        return requiresNew.execute(ignored -> claimEligibleRetry(runId, now));
    }

    /** Queues the same retryable run, preserving its import window and pagination state. */
    private Optional<MailImportRun> claimEligibleRetry(UUID runId, OffsetDateTime now) {
        if (runs.queueEligibleRetry(runId, now) != 1) return Optional.empty();
        MailImportRunEntity queued = runs.findById(runId).orElseThrow();
        outbox.getObject().appendInitialRunQueued(queued.getId(), queued.getUserId(), now);
        return Optional.of(
                MailImportRun.queued(queued.getId(), queued.getUserId(), queued.getConnectionId()));
    }

    private boolean owns(MailImportRunEntity run, ClaimedRunSlice slice) {
        return slice.leaseOwner().equals(run.getLeaseOwner())
                && slice.leaseGeneration() == run.getLeaseGeneration()
                && run.getLeaseUntil() != null
                && run.getLeaseUntil().isAfter(OffsetDateTime.now(clock));
    }

    @Override
    public boolean renewLeaseInNewTransaction(
            ClaimedRunSlice slice, OffsetDateTime now, OffsetDateTime leaseUntil) {
        return Boolean.TRUE.equals(
                requiresNew.execute(
                        ignored ->
                                runs.renewLease(
                                                slice.runId(), slice.leaseOwner(), slice.leaseGeneration(), now, leaseUntil)
                                        == 1));
    }
}
