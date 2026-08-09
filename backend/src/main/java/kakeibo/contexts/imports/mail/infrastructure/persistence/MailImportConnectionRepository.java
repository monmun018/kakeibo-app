package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

/** Spring Data access to connection identities. */
public interface MailImportConnectionRepository
    extends JpaRepository<MailImportConnectionEntity, UUID> {

  Optional<MailImportConnectionEntity> findFirstByUserIdAndStatusNotIn(
      UUID userId, Collection<String> statuses);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<MailImportConnectionEntity> findLockedById(UUID id);
}
