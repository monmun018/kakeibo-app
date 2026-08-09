package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Queries supporting short, fenced run ownership transactions. */
public interface MailImportRunRepository extends JpaRepository<MailImportRunEntity, UUID> {
  @Modifying
  @Query(
      """
      update MailImportRunEntity r set r.status = 'RUNNING', r.leaseOwner = :workerId,
      r.leaseUntil = :leaseUntil, r.leaseGeneration = r.leaseGeneration + 1, r.updatedAt = :now
      where r.id = :runId and r.status in ('QUEUED', 'FAILED_RETRYABLE')
      and (r.leaseUntil is null or r.leaseUntil < :now) and r.deadlineAt > :now
      """)
  int claim(
      @Param("runId") UUID runId,
      @Param("workerId") UUID workerId,
      @Param("now") OffsetDateTime now,
      @Param("leaseUntil") OffsetDateTime leaseUntil);

  @Modifying
  @Query(
      """
      update MailImportRunEntity r set r.status = :status, r.nextPageToken = :nextPageToken,
      r.leaseOwner = null, r.leaseUntil = null, r.updatedAt = :now
      where r.id = :runId and r.leaseOwner = :owner and r.leaseGeneration = :generation
      """)
  int complete(
      @Param("runId") UUID runId,
      @Param("owner") UUID owner,
      @Param("generation") long generation,
      @Param("nextPageToken") String nextPageToken,
      @Param("status") String status,
      @Param("now") OffsetDateTime now);

  Optional<MailImportRunEntity> findById(UUID id);
}
