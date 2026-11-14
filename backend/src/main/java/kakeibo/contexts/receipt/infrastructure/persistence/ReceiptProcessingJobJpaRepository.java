package kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptProcessingJobJpaRepository
        extends JpaRepository<ReceiptProcessingJobEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            """
                        select j from ReceiptProcessingJobEntity j
                        join fetch j.receipt
                        where j.id = :jobId
                        """)
    Optional<ReceiptProcessingJobEntity> findForUpdate(@Param("jobId") UUID jobId);

    @Query(
            """
                        select j from ReceiptProcessingJobEntity j
                        where j.receipt.id = :receiptId
                        order by j.createdAt desc
                        """)
    List<ReceiptProcessingJobEntity> findAllByReceiptOrderByCreatedAtDesc(
            @Param("receiptId") UUID receiptId);

    @Query(
            """
                        select j from ReceiptProcessingJobEntity j
                        where j.receipt.id = :receiptId
                            and j.jobStatus in ('QUEUED', 'RUNNING')
                        order by j.createdAt desc
                        """)
    List<ReceiptProcessingJobEntity> findActiveByReceiptId(@Param("receiptId") UUID receiptId);

    @Query(
            """
                        select max(j.attemptNo) from ReceiptProcessingJobEntity j
                        where j.receipt.id = :receiptId
                        """)
    Integer findMaxAttemptNo(@Param("receiptId") UUID receiptId);

    @Query(
            """
                        select j from ReceiptProcessingJobEntity j
                        join fetch j.receipt
                        where j.jobStatus = 'QUEUED'
                            and j.startedAt is null
                            and j.queuedAt < :cutoff
                        """)
    List<ReceiptProcessingJobEntity> findQueuedTimedOut(@Param("cutoff") OffsetDateTime cutoff);

    @Query(
            """
                        select j from ReceiptProcessingJobEntity j
                        join fetch j.receipt
                        where j.jobStatus = 'RUNNING'
                            and j.lastHeartbeatAt is not null
                            and j.lastHeartbeatAt < :cutoff
                        """)
    List<ReceiptProcessingJobEntity> findRunningTimedOut(@Param("cutoff") OffsetDateTime cutoff);
}
