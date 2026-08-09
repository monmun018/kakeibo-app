package kakeibo.contexts.imports.mail.infrastructure.persistence;

import com.github.f4b6a3.uuid.UuidCreator;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.FailureClass;
import kakeibo.contexts.imports.mail.application.port.ImportWindow;
import kakeibo.contexts.imports.mail.application.port.MailImportRunStore;
import kakeibo.contexts.imports.mail.domain.run.MailImportRun;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Implements fenced run mutations in short independent transactions. */
@Component
@RequiredArgsConstructor
public class JpaMailImportRunStore implements MailImportRunStore {
  private static final int SLICE_MESSAGE_BUDGET = 100;
  private final MailImportRunRepository runs;
  private final MailImportConnectionRepository connections;
  private final MailImportRunItemRepository runItems;

  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public Optional<ClaimedRunSlice> claimSlice(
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
            run.getDeadlineAt(),
            run.getUserId(),
            run.getConnectionId(),
            alias,
            new ImportWindow(run.getReceivedAfter(), run.getReceivedBefore()),
            run.getNextPageToken(),
            Math.toIntExact(processed),
            Math.max(0, SLICE_MESSAGE_BUDGET - Math.toIntExact(processed))));
  }

  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean failRetryablyAndReleaseLeaseInNewTransaction(
      ClaimedRunSlice slice,
      int attemptCount,
      OffsetDateTime nextAttemptAt,
      FailureClass failureClass) {
    return runs.findForFence(slice.runId())
        .filter(run -> owns(run, slice))
        .map(
            run -> {
              run.setStatus(RunStatus.FAILED_RETRYABLE.name());
              run.setAttemptCount(attemptCount);
              run.setNextAttemptAt(nextAttemptAt);
              run.setFailureClass(failureClass.name());
              run.setLeaseOwner(null);
              run.setLeaseUntil(null);
              run.setUpdatedAt(OffsetDateTime.now());
              return true;
            })
        .orElse(false);
  }

  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean completeAndAppendContinuationInNewTransaction(
      ClaimedRunSlice slice, String nextPageToken, RunStatus status, OffsetDateTime now) {
    return runs.complete(
            slice.runId(),
            slice.leaseOwner(),
            slice.leaseGeneration(),
            nextPageToken,
            status.name(),
            now)
        == 1;
  }

  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public Optional<MailImportRun> claimEligibleRetryAndAppendInNewTransaction(
      UUID runId, OffsetDateTime now) {
    return runs.findById(runId)
        .filter(
            run ->
                RunStatus.FAILED_RETRYABLE.name().equals(run.getStatus())
                    && run.getAttemptCount() < 3
                    && run.getNextAttemptAt() != null
                    && !run.getNextAttemptAt().isAfter(now))
        .map(
            prior -> {
              MailImportRunEntity continuation = new MailImportRunEntity();
              continuation.setId(UuidCreator.getTimeOrderedEpoch());
              continuation.setConnectionId(prior.getConnectionId());
              continuation.setUserId(prior.getUserId());
              continuation.setRange(prior.getRange());
              continuation.setStatus(RunStatus.QUEUED.name());
              continuation.setReceivedAfter(prior.getReceivedAfter());
              continuation.setReceivedBefore(prior.getReceivedBefore());
              continuation.setNextPageToken(prior.getNextPageToken());
              continuation.setAttemptCount(prior.getAttemptCount());
              continuation.setDeadlineAt(prior.getDeadlineAt());
              continuation.setCreatedAt(now);
              continuation.setUpdatedAt(now);
              runs.save(continuation);
              prior.setStatus(RunStatus.TIMED_OUT.name());
              prior.setUpdatedAt(now);
              return MailImportRun.queued(
                  continuation.getId(), continuation.getUserId(), continuation.getConnectionId());
            });
  }

  private static boolean owns(MailImportRunEntity run, ClaimedRunSlice slice) {
    return slice.leaseOwner().equals(run.getLeaseOwner())
        && slice.leaseGeneration() == run.getLeaseGeneration()
        && run.getLeaseUntil() != null
        && run.getLeaseUntil().isAfter(OffsetDateTime.now());
  }
}
