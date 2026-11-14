package kakeibo.contexts.dataportability.shared.application;

import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages atomic persistence of terminal export job status and corresponding outbox integration
 * facts.
 */
@Service
@RequiredArgsConstructor
public class ExportJobCompletionService {

    private final ExportJobRepository jobs;
    private final ExportJobEvents events;
    private final UuidGenerator ids;

    /**
     * Transitions an export job to COMPLETED state and appends an ExportJobCompletedV1 outbox event.
     *
     * @param jobId unique identifier of the export job
     * @param filePath storage path where generated export artifact is stored
     * @param fileSizeBytes size of generated artifact in bytes
     * @param rowCount count of data rows or entities written to export artifact
     * @param completedAt timestamp when the file generation completed
     * @return the updated COMPLETED export job
     */
    @Transactional
    public ExportJob complete(
            UUID jobId, String filePath, long fileSizeBytes, int rowCount, OffsetDateTime completedAt) {
        // Step 1: Query existing export job aggregate
        ExportJob current =
                jobs.findById(jobId).orElseThrow(() -> new NotFoundException("Export job not found"));

        // Step 2: Transition and persist completed state
        ExportJob completed =
                jobs.save(current.markCompleted(filePath, fileSizeBytes, rowCount, completedAt));

        // Step 3: Append versioned completion domain event atomically in the same transaction
        events.append(
                new ExportJobCompletedV1(
                        ids.generate(),
                        completed.userId(),
                        completed.id(),
                        completed.exportType(),
                        completedAt));

        return completed;
    }

    /**
     * Transitions an export job to FAILED state and appends an ExportJobFailedV1 outbox event.
     *
     * @param jobId unique identifier of the export job
     * @param errorMessage human-readable error description
     * @param failedAt timestamp when the failure occurred
     * @return the updated FAILED export job
     */
    @Transactional
    public ExportJob fail(UUID jobId, String errorMessage, OffsetDateTime failedAt) {
        // Step 1: Query existing export job aggregate
        ExportJob current =
                jobs.findById(jobId).orElseThrow(() -> new NotFoundException("Export job not found"));

        // Step 2: Transition and persist failed state
        ExportJob failed = jobs.save(current.markFailed(errorMessage, failedAt));

        // Step 3: Append versioned failure domain event atomically in the same transaction
        events.append(
                new ExportJobFailedV1(
                        ids.generate(), failed.userId(), failed.id(), failed.exportType(), failedAt));

        return failed;
    }
}
