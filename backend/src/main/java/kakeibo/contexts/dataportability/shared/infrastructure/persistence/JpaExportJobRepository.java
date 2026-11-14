package kakeibo.contexts.dataportability.shared.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.shared.domain.ExportFormat;
import kakeibo.contexts.dataportability.shared.domain.ExportJob;
import kakeibo.contexts.dataportability.shared.domain.ExportJobRepository;
import kakeibo.contexts.dataportability.shared.domain.ExportScope;
import kakeibo.contexts.dataportability.shared.domain.ExportStatus;
import kakeibo.contexts.dataportability.shared.domain.ExportType;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA-backed adapter implementing the ExportJob domain repository port. */
@Repository
public class JpaExportJobRepository implements ExportJobRepository {

    private final ExportJobJpaRepository jpaRepository;

    /** Creates the adapter wrapping Spring Data JPA. */
    public JpaExportJobRepository(ExportJobJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public ExportJob save(ExportJob job) {
        ExportJobEntity entity = jpaRepository.findById(job.id()).orElseGet(ExportJobEntity::new);
        copyToEntity(job, entity);
        ExportJobEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ExportJob> findById(UUID id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ExportJob> findByIdAndUserId(UUID id, UUID userId) {
        return jpaRepository.findByIdAndUserId(id, userId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExportJob> findByUserId(UUID userId, int limit) {
        return jpaRepository.findByUserIdWithLimit(userId, limit).stream().map(this::toDomain).toList();
    }

    /**
     * Atomically claims one queued export job using {@code FOR UPDATE SKIP LOCKED}, transitions it
     * to {@code PROCESSING} with the current {@code startedAt} timestamp, and returns the updated
     * domain record, or empty when no claimable job exists.
     */
    @Override
    @Transactional
    public Optional<ExportJob> claimNextQueuedJob() {
        return jpaRepository
                .claimNextQueuedJob()
                .map(
                        entity -> {
                            entity.setStatus(ExportStatus.PROCESSING.name());
                            entity.setStartedAt(OffsetDateTime.now());
                            ExportJobEntity saved = jpaRepository.save(entity);
                            return toDomain(saved);
                        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExportJob> findExpiredJobs(OffsetDateTime now, int limit) {
        return jpaRepository.findExpiredJobs(now, limit).stream().map(this::toDomain).toList();
    }

    private void copyToEntity(ExportJob domain, ExportJobEntity entity) {
        entity.setId(domain.id());
        entity.setUserId(domain.userId());
        entity.setExportType(domain.exportType().name());
        entity.setFormat(domain.format().name());
        entity.setScope(domain.scope() != null ? domain.scope().name() : null);
        entity.setFiltersJson(domain.filtersJson());
        entity.setStatus(domain.status().name());
        entity.setFilePath(domain.filePath());
        entity.setFileSizeBytes(domain.fileSizeBytes());
        entity.setRowCount(domain.rowCount());
        entity.setErrorMessage(domain.errorMessage());
        entity.setStartedAt(domain.startedAt());
        entity.setCompletedAt(domain.completedAt());
        entity.setExpiresAt(domain.expiresAt());
        entity.setCreatedAt(domain.createdAt());
    }

    private ExportJob toDomain(ExportJobEntity entity) {
        return new ExportJob(
                entity.getId(),
                entity.getUserId(),
                ExportType.valueOf(entity.getExportType()),
                ExportFormat.valueOf(entity.getFormat()),
                entity.getScope() != null ? ExportScope.valueOf(entity.getScope()) : null,
                entity.getFiltersJson(),
                ExportStatus.valueOf(entity.getStatus()),
                entity.getFilePath(),
                entity.getFileSizeBytes(),
                entity.getRowCount(),
                entity.getErrorMessage(),
                entity.getStartedAt(),
                entity.getCompletedAt(),
                entity.getExpiresAt(),
                entity.getCreatedAt());
    }
}
