package kakeibo.contexts.identity.auth.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data access for authentication security events. */
public interface AuthSecurityEventJpaRepository
    extends JpaRepository<AuthSecurityEventEntity, UUID> {}
