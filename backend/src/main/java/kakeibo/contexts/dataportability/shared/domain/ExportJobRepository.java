package kakeibo.contexts.dataportability.shared.domain;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Domain port for persisting and querying export job lifecycle aggregates. */
public interface ExportJobRepository {

    /** Saves an export job aggregate. */
    ExportJob save(ExportJob job);

    /** Finds a job by its unique identifier. */
    Optional<ExportJob> findById(UUID id);

    /** Finds a job by its unique identifier and owning user. */
    Optional<ExportJob> findByIdAndUserId(UUID id, UUID userId);

    /** Lists recent export jobs belonging to a specific user. */
    List<ExportJob> findByUserId(UUID userId, int limit);

    /** Locks and returns the next pending queued job for execution. */
    Optional<ExportJob> claimNextQueuedJob();

    /** Finds jobs that have passed their expiration timestamp and are candidates for cleanup. */
    List<ExportJob> findExpiredJobs(OffsetDateTime now, int limit);
}
