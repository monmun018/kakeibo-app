package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to run-local idempotency records. */
public interface MailImportRunItemRepository extends JpaRepository<MailImportRunItemEntity, UUID> {
  boolean existsByRunIdAndMessageFingerprint(UUID runId, String messageFingerprint);

  long countByRunId(UUID runId);
}
