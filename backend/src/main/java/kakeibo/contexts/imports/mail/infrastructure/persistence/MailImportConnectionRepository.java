package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access to connection identities. */
public interface MailImportConnectionRepository
    extends JpaRepository<MailImportConnectionEntity, UUID> {}
