package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to provider-event-deduplicated candidate records. */
public interface MailImportCandidateRepository
    extends JpaRepository<MailImportCandidateEntity, UUID> {
  Optional<MailImportCandidateEntity>
      findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
          UUID userId, String provider, String providerMessageType, String providerTransactionId);
}
