package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to expiring verification sessions. */
public interface MailImportVerificationSessionRepository
    extends JpaRepository<MailImportVerificationSessionEntity, UUID> {}
