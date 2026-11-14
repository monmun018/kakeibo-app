package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Queries supporting short, fenced run ownership transactions. */
public interface MailRunJpaRepository extends JpaRepository<MailImportRunEntity, UUID> {
    @Modifying
    @Query(
            """
            update MailImportRunEntity r set r.status = 'RUNNING', r.leaseOwner = :workerId,
            r.leaseUntil = :leaseUntil, r.leaseGeneration = r.leaseGeneration + 1, r.updatedAt = :now
            where r.id = :runId and (r.status = 'QUEUED'
            or (r.status = 'RUNNING' and r.leaseUntil < :now and r.deadlineAt > :now))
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
            and r.leaseUntil > :now
            """)
    int complete(
            @Param("runId") UUID runId,
            @Param("owner") UUID owner,
            @Param("generation") long generation,
            @Param("nextPageToken") String nextPageToken,
            @Param("status") String status,
            @Param("now") OffsetDateTime now);

    @Modifying
    @Query(
            "update MailImportRunEntity r set r.leaseUntil = :leaseUntil, r.updatedAt = :now where r.id = :runId and r.leaseOwner = :owner and r.leaseGeneration = :generation and r.leaseUntil > :now")
    int renewLease(
            @Param("runId") UUID runId,
            @Param("owner") UUID owner,
            @Param("generation") long generation,
            @Param("now") OffsetDateTime now,
            @Param("leaseUntil") OffsetDateTime leaseUntil);

    @Modifying
    @Query(
            """
            update MailImportRunEntity r set r.status = case when r.status = 'QUEUED' then 'PARTIAL' else 'TIMED_OUT' end,
            r.nextPageToken = null, r.leaseOwner = null, r.leaseUntil = null, r.updatedAt = :now
            where r.status in ('QUEUED', 'RUNNING') and r.deadlineAt <= :now
            """)
    int terminalizeOverdueRuns(@Param("now") OffsetDateTime now);

    Optional<MailImportRunEntity> findById(UUID id);

    Optional<MailImportRunEntity> findByIdAndUserId(UUID id, UUID userId);

    List<MailImportRunEntity> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @Query(
            "select r from MailImportRunEntity r where r.connectionId = :connectionId and r.status in ('QUEUED', 'RUNNING', 'FAILED_RETRYABLE') order by r.createdAt asc")
    List<MailImportRunEntity> findActiveByConnectionId(@Param("connectionId") UUID connectionId);

    @Query(
            "select r from MailImportRunEntity r where r.status = 'FAILED_RETRYABLE' and r.attemptCount < 3 and r.nextAttemptAt <= :now order by r.nextAttemptAt asc")
    List<MailImportRunEntity> findRetryEligibleForUpdate(
            @Param("now") OffsetDateTime now, Pageable page);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update MailImportRunEntity r set r.status = 'QUEUED', r.nextAttemptAt = null, r.failureClass = 'NONE', r.updatedAt = :now where r.id = :runId and r.status = 'FAILED_RETRYABLE' and r.attemptCount < 3 and r.nextAttemptAt <= :now")
    int queueEligibleRetry(@Param("runId") UUID runId, @Param("now") OffsetDateTime now);

    /** Locks one run while a fenced multi-row outcome is committed. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from MailImportRunEntity r where r.id = :runId")
    Optional<MailImportRunEntity> findForFence(@Param("runId") UUID runId);
}
