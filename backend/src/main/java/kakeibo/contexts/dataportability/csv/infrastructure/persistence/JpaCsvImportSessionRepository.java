package kakeibo.contexts.dataportability.csv.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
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

    private static final int LONG_BYTE_COUNT = Long.BYTES;

    private final CsvImportSessionJpaRepository jpaRepository;
    private final EntityManager entityManager;

    /** Creates the adapter wrapping Spring Data JPA and native PostgreSQL advisory locks. */
    public JpaCsvImportSessionRepository(
            CsvImportSessionJpaRepository jpaRepository, EntityManager entityManager) {
        this.jpaRepository = jpaRepository;
        this.entityManager = entityManager;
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
    @Transactional
    public Optional<CsvImportSession> findByIdAndUserIdForUpdate(UUID id, UUID userId) {
        return jpaRepository.findByIdAndUserIdForUpdate(id, userId).map(this::toDomain);
    }

    @Override
    public void acquireUserCommitLock(UUID userId, String namespace) {
        long lockKey = computeAdvisoryLockKey(userId, namespace);
        entityManager
                .createNativeQuery("SELECT pg_advisory_xact_lock(:lockKey)")
                .setParameter("lockKey", lockKey)
                .getSingleResult();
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

    private long computeAdvisoryLockKey(UUID userId, String namespace) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String rawKey = namespace + ":" + userId;
            byte[] hashBytes = digest.digest(rawKey.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(hashBytes, 0, LONG_BYTE_COUNT).getLong();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 digest algorithm is unavailable", ex);
        }
    }

    private void copyToEntity(CsvImportSession domain, CsvImportSessionEntity entity) {
        entity.setId(domain.id());
        entity.setUserId(domain.userId());
        entity.setOriginalFilename(domain.originalFilename());
        entity.setFileSha256(domain.fileSha256());
        entity.setDetectedEncoding(domain.detectedEncoding());
        entity.setDetectedDelimiter(String.valueOf(domain.detectedDelimiter()));
        entity.setPresetId(domain.presetId());
        entity.setPresetSchemaVersion(domain.presetSchemaVersion());
        entity.setPresetOptionsJson(domain.presetOptionsJson());
        if (entity.getColumnMappingJson() == null) {
            entity.setColumnMappingJson("{}");
        }
        entity.setPreviewRowsJson(domain.previewRowsJson());
        entity.setRawPayloadPath(domain.rawPayloadPath());
        entity.setTotalRows(domain.totalRows());
        entity.setValidRows(domain.validRows());
        entity.setErrorRows(domain.errorRows());
        entity.setUnmatchedStrategy(domain.unmatchedStrategy().name());
        entity.setStatus(domain.status().name());
        entity.setCommittedCount(domain.committedCount());
        entity.setSkippedCount(domain.skippedCount());
        entity.setFilteredCount(domain.filteredCount());
        entity.setDuplicateCount(domain.duplicateCount());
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
                entity.getPresetId(),
                entity.getPresetSchemaVersion(),
                entity.getPresetOptionsJson(),
                entity.getPreviewRowsJson(),
                entity.getRawPayloadPath(),
                entity.getTotalRows(),
                entity.getValidRows(),
                entity.getErrorRows(),
                UnmatchedFieldStrategy.valueOf(entity.getUnmatchedStrategy()),
                CsvImportStatus.valueOf(entity.getStatus()),
                entity.getCommittedCount(),
                entity.getSkippedCount(),
                entity.getFilteredCount(),
                entity.getDuplicateCount(),
                entity.getErrorReportPath(),
                entity.getTargetAccountId(),
                entity.getTargetCategoryId(),
                entity.getCreatedAt(),
                entity.getExpiresAt());
    }
}
