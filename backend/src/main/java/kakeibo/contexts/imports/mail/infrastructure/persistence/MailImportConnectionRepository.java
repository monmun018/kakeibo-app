package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access to connection identities. */
public interface MailImportConnectionRepository
    extends JpaRepository<MailImportConnectionEntity, UUID> {

  Optional<MailImportConnectionEntity> findFirstByUserIdAndStatusNotIn(
      UUID userId, Collection<String> statuses);

  /** Serializes manual-run creation for a user's current import connection. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select c from MailImportConnectionEntity c where c.userId = :userId and c.status not in :statuses order by c.createdAt asc")
  Optional<MailImportConnectionEntity> findFirstLockedByUserIdAndStatusNotIn(
      @Param("userId") UUID userId, @Param("statuses") Collection<String> statuses);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<MailImportConnectionEntity> findLockedById(UUID id);
}
