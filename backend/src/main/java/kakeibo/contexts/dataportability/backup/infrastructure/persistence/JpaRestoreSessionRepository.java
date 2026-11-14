package kakeibo.contexts.dataportability.backup.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JPA adapter implementing the RestoreSessionRepository domain port. */
@Repository
public class JpaRestoreSessionRepository implements RestoreSessionRepository {

    private final RestoreSessionJpaRepository jpaRepository;
    private final EntityManager entityManager;

    /** Constructs the JPA adapter without an EntityManager for lightweight unit tests. */
    public JpaRestoreSessionRepository(RestoreSessionJpaRepository jpaRepository) {
        this(jpaRepository, null);
    }

    /** Constructs the JPA adapter wrapping the Spring Data repository and entity manager. */
    @Autowired
    public JpaRestoreSessionRepository(
            RestoreSessionJpaRepository jpaRepository, EntityManager entityManager) {
        this.jpaRepository = jpaRepository;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public RestoreSession save(RestoreSession session) {
        RestoreSessionEntity entity =
                jpaRepository.findById(session.id()).orElseGet(RestoreSessionEntity::new);
        copyToEntity(session, entity);
        RestoreSessionEntity saved = jpaRepository.save(entity);
        return toDomain(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RestoreSession> findByIdAndUserId(UUID id, UUID userId) {
        return jpaRepository.findByIdAndUserId(id, userId).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RestoreSession> findById(UUID id) {
        return jpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestoreSession> findByUserId(UUID userId, int limit) {
        return jpaRepository.findByUserIdWithLimit(userId, limit).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestoreSession> findExpiredSessions(OffsetDateTime now, int limit) {
        return jpaRepository.findExpiredSessions(now, limit).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RestoreSession> findCleanupPendingSessions(int limit) {
        return jpaRepository.findCleanupPendingSessions(limit).stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsCleanupPendingByUserId(UUID userId) {
        return jpaRepository.existsCleanupPendingByUserId(userId);
    }

    /**
     * Acquires a transaction-scoped non-key update lock on the user row so concurrent restore
     * commits serialize without blocking foreign-key {@code KEY SHARE} checks from ledger writes.
     */
    @Override
    public void lockUserForRestore(UUID userId) {
        if (entityManager != null) {
            entityManager
                    .createNativeQuery("SELECT id FROM users WHERE id = :userId FOR NO KEY UPDATE")
                    .setParameter("userId", userId)
                    .getResultList();
        }
    }

    private void copyToEntity(RestoreSession domain, RestoreSessionEntity entity) {
        entity.setId(domain.id());
        entity.setUserId(domain.userId());
        entity.setStrategy(domain.strategy() != null ? domain.strategy().name() : null);
        entity.setStatus(domain.status().name());
        entity.setManifestJson(domain.manifestJson());
        entity.setPreviewJson(domain.previewJson());
        entity.setFilePath(domain.filePath());
        entity.setCleanupSourceDocumentVersions(domain.cleanupSourceDocumentVersions());
        entity.setErrorMessage(domain.errorMessage());
        entity.setCreatedAt(domain.createdAt());
        entity.setCompletedAt(domain.completedAt());
        entity.setExpiresAt(domain.expiresAt());
    }

    private RestoreSession toDomain(RestoreSessionEntity entity) {
        return new RestoreSession(
                entity.getId(),
                entity.getUserId(),
                entity.getStrategy() != null ? RestoreStrategy.valueOf(entity.getStrategy()) : null,
                RestoreStatus.valueOf(entity.getStatus()),
                entity.getManifestJson(),
                entity.getPreviewJson(),
                entity.getFilePath(),
                entity.getCleanupSourceDocumentVersions(),
                entity.getErrorMessage(),
                entity.getCreatedAt(),
                entity.getCompletedAt(),
                entity.getExpiresAt());
    }
}
