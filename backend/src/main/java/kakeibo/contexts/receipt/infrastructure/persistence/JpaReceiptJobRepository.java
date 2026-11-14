package kakeibo.contexts.receipt.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptJobRepository;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Implements receipt job history, claim and timeout queries with Spring Data JPA. */
@Component
@RequiredArgsConstructor
public class JpaReceiptJobRepository implements ReceiptJobRepository {
    private final ReceiptProcessingJobRepository repository;
    private final ReceiptSessionRepository sessions;
    private final ReceiptPersistenceMapper mapper;

    @Override
    public ReceiptProcessingJob save(ReceiptProcessingJob job) {
        ReceiptProcessingJobEntity entity =
                job.getId() == null
                        ? new ReceiptProcessingJobEntity()
                        : repository.findById(job.getId()).orElseGet(ReceiptProcessingJobEntity::new);
        ReceiptSessionEntity receipt = sessions.getReferenceById(job.getReceiptId());
        return mapper.toModel(repository.save(mapper.updateEntity(job, entity, receipt)));
    }

    @Override
    public Optional<ReceiptProcessingJob> findForUpdate(UUID jobId) {
        return repository.findForUpdate(jobId).map(mapper::toModel);
    }

    @Override
    public List<ReceiptProcessingJob> findAll(UUID receiptId) {
        return repository.findAllByReceiptOrderByCreatedAtDesc(receiptId).stream()
                .map(mapper::toModel)
                .toList();
    }

    @Override
    public List<ReceiptProcessingJob> findActive(UUID receiptId) {
        return repository.findActiveByReceiptId(receiptId).stream().map(mapper::toModel).toList();
    }

    @Override
    public int findMaxAttemptNo(UUID receiptId) {
        Integer result = repository.findMaxAttemptNo(receiptId);
        return result == null ? 0 : result;
    }

    @Override
    public List<ReceiptProcessingJob> findQueuedTimedOut(OffsetDateTime cutoff) {
        return repository.findQueuedTimedOut(cutoff).stream().map(mapper::toModel).toList();
    }

    @Override
    public List<ReceiptProcessingJob> findRunningTimedOut(OffsetDateTime cutoff) {
        return repository.findRunningTimedOut(cutoff).stream().map(mapper::toModel).toList();
    }
}
