package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to content-free message audit records. */
public interface MailImportMessageRepository extends JpaRepository<MailImportMessageEntity, UUID> {
  Optional<MailImportMessageEntity> findByUserIdAndMessageFingerprint(
      UUID userId, String messageFingerprint);
}
