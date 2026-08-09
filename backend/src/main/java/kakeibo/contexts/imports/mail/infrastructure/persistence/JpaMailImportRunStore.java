package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.application.port.ImportWindow;
import kakeibo.contexts.imports.mail.application.port.MailImportOutboxPort;
import kakeibo.contexts.imports.mail.application.port.MailImportRunStore;
import kakeibo.contexts.imports.mail.domain.run.MailImportRun;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Implements fenced run mutations in short independent transactions. */
@Component
public class JpaMailImportRunStore implements MailImportRunStore {
  private static final int SLICE_MESSAGE_BUDGET = 100;
  private final MailImportRunRepository runs;
  private final MailImportConnectionRepository connections;
  private final MailImportRunItemRepository runItems;
  private final ObjectProvider<MailImportOutboxPort> outbox;
  private final TransactionTemplate requiresNew;

  public JpaMailImportRunStore(
      MailImportRunRepository runs,
      MailImportConnectionRepository connections,
      MailImportRunItemRepository runItems,
      ObjectProvider<MailImportOutboxPort> outbox,
      PlatformTransactionManager transactionManager) {
    this.runs = runs;
    this.connections = connections;
    this.runItems = runItems;
    this.outbox = outbox;
    this.requiresNew = new TransactionTemplate(transactionManager);
    this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
            Math.max(0, SLICE_MESSAGE_BUDGET - Math.toIntExact(processed)),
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
              run.setUpdatedAt(OffsetDateTime.now());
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
    RunStatus persistedStatus = nextPageToken == null ? status : RunStatus.QUEUED;
    if (runs.complete(
            slice.runId(),
            slice.leaseOwner(),
            slice.leaseGeneration(),
            nextPageToken,
            persistedStatus.name(),
            now)
        != 1) return false;
    if (nextPageToken != null) {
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
    return runs.findForFence(runId)
        .filter(
            run ->
                RunStatus.FAILED_RETRYABLE.name().equals(run.getStatus())
                    && run.getAttemptCount() < 3
                    && run.getNextAttemptAt() != null
                    && !run.getNextAttemptAt().isAfter(now))
        .map(
            prior -> {
              prior.setStatus(RunStatus.QUEUED.name());
              prior.setNextAttemptAt(null);
              prior.setFailureClass(FailureClass.NONE.name());
              prior.setUpdatedAt(now);
              outbox.getObject().appendInitialRunQueued(prior.getId(), prior.getUserId(), now);
              return MailImportRun.queued(
                  prior.getId(), prior.getUserId(), prior.getConnectionId());
            });
  }

  private static boolean owns(MailImportRunEntity run, ClaimedRunSlice slice) {
    return slice.leaseOwner().equals(run.getLeaseOwner())
        && slice.leaseGeneration() == run.getLeaseGeneration()
        && run.getLeaseUntil() != null
        && run.getLeaseUntil().isAfter(OffsetDateTime.now());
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
