package kakeibo.contexts.imports.mail.application.port;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.run.MailImportRange;

/** Persistence boundary for coalescing an active run and creating a new queued run. */
public interface MailImportRunCreationStore {
  Optional<UUID> findActiveRunId(UUID userId);

  UUID createQueuedRun(UUID userId, MailImportRange range, OffsetDateTime now);
}
