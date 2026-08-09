package kakeibo.contexts.imports.mail.infrastructure.persistence;

import com.github.f4b6a3.uuid.UuidCreator;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailImportConnectionNotReadyException;
import kakeibo.contexts.imports.mail.application.port.MailImportRunCreationStore;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;
import kakeibo.contexts.imports.mail.domain.run.RunStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Maps the run-creation application boundary to the Mail Import JPA tables. */
@Component
@RequiredArgsConstructor
public class JpaMailImportRunCreationStore implements MailImportRunCreationStore {
  private final MailImportRunRepository runs;
  private final MailImportConnectionRepository connections;

  @Override
  public Optional<UUID> findActiveRunId(UUID userId) {
    return connections
        .findFirstLockedByUserIdAndStatusNotIn(userId, List.of("DISABLED", "ROTATED"))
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
            .findFirstLockedByUserIdAndStatusNotIn(userId, List.of("DISABLED", "ROTATED"))
            .orElseThrow(MailImportConnectionNotReadyException::new);
    MailImportRunEntity run = new MailImportRunEntity();
    run.setId(UuidCreator.getTimeOrderedEpoch());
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
}
