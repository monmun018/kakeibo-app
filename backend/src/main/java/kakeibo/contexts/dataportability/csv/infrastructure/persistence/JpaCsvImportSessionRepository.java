package kakeibo.contexts.dataportability.csv.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSession;
import kakeibo.contexts.dataportability.csv.domain.CsvImportSessionRepository;
import kakeibo.contexts.dataportability.csv.domain.CsvImportStatus;
import kakeibo.contexts.dataportability.csv.domain.UnmatchedFieldStrategy;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA-backed adapter implementing the CsvImportSessionRepository domain port. */
@Repository
public class JpaCsvImportSessionRepository implements CsvImportSessionRepository {

    private final CsvImportSessionJpaRepository jpaRepository;

    /** Creates the adapter wrapping Spring Data JPA. */
    public JpaCsvImportSessionRepository(CsvImportSessionJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public CsvImportSession save(CsvImportSession session) {
        CsvImportSessionEntity entity =
                jpaRepository.findById(session.id()).orElseGet(CsvImportSessionEntity::new);
        copyToEntity(session, entity);
        CsvImportSessionEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CsvImportSession> findByIdAndUserId(UUID id, UUID userId) {
        return jpaRepository.findByIdAndUserId(id, userId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CsvImportSession> findByUserId(UUID userId, int limit) {
        return jpaRepository.findByUserIdWithLimit(userId, limit).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CsvImportSession> findExpiredSessions(OffsetDateTime now, int limit) {
        return jpaRepository.findExpiredSessions(now, limit).stream().map(this::toDomain).toList();
    }

    private void copyToEntity(CsvImportSession domain, CsvImportSessionEntity entity) {
        entity.setId(domain.id());
        entity.setUserId(domain.userId());
        entity.setOriginalFilename(domain.originalFilename());
        entity.setFileSha256(domain.fileSha256());
        entity.setDetectedEncoding(domain.detectedEncoding());
        entity.setDetectedDelimiter(String.valueOf(domain.detectedDelimiter()));
        entity.setColumnMappingJson(domain.columnMappingJson());
        entity.setPreviewRowsJson(domain.previewRowsJson());
        entity.setRawPayloadPath(domain.rawPayloadPath());
        entity.setTotalRows(domain.totalRows());
        entity.setValidRows(domain.validRows());
        entity.setErrorRows(domain.errorRows());
        entity.setUnmatchedStrategy(domain.unmatchedStrategy().name());
        entity.setStatus(domain.status().name());
        entity.setCommittedCount(domain.committedCount());
        entity.setSkippedCount(domain.skippedCount());
        entity.setErrorReportPath(domain.errorReportPath());
        entity.setTargetAccountId(domain.targetAccountId());
        entity.setTargetCategoryId(domain.targetCategoryId());
        entity.setCreatedAt(domain.createdAt());
        entity.setExpiresAt(domain.expiresAt());
    }

    private CsvImportSession toDomain(CsvImportSessionEntity entity) {
        char delimiter =
                entity.getDetectedDelimiter() != null && !entity.getDetectedDelimiter().isEmpty()
                        ? entity.getDetectedDelimiter().charAt(0)
                        : ',';

        return new CsvImportSession(
                entity.getId(),
                entity.getUserId(),
                entity.getOriginalFilename(),
                entity.getFileSha256(),
                entity.getDetectedEncoding(),
                delimiter,
                entity.getColumnMappingJson(),
                entity.getPreviewRowsJson(),
                entity.getRawPayloadPath(),
                entity.getTotalRows(),
                entity.getValidRows(),
                entity.getErrorRows(),
                UnmatchedFieldStrategy.valueOf(entity.getUnmatchedStrategy()),
                CsvImportStatus.valueOf(entity.getStatus()),
                entity.getCommittedCount(),
                entity.getSkippedCount(),
                entity.getErrorReportPath(),
                entity.getTargetAccountId(),
                entity.getTargetCategoryId(),
                entity.getCreatedAt(),
                entity.getExpiresAt());
    }
}
