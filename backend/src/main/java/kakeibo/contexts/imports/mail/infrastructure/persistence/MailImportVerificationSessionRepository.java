package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

/** Spring Data access to expiring verification sessions. */
public interface MailImportVerificationSessionRepository
    extends JpaRepository<MailImportVerificationSessionEntity, UUID> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<MailImportVerificationSessionEntity> findLockedById(UUID id);
}
