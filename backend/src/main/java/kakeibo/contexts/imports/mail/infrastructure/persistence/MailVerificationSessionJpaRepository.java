package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data access to expiring verification sessions. */
public interface MailVerificationSessionJpaRepository
        extends JpaRepository<MailImportVerificationSessionEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<MailImportVerificationSessionEntity> findLockedById(UUID id);

    Optional<MailImportVerificationSessionEntity> findByRedirectNonceHash(String redirectNonceHash);

    @Modifying
    @Transactional
    @Query(
            value =
                    """
                    UPDATE mail_import_verification_sessions session
                    SET redirect_nonce_hash = :nonceHash,
                            redirect_nonce_expires_at = :expiresAt,
                            redirect_nonce_consumed_at = NULL
                    FROM mail_import_connections connection
                    WHERE session.id = :sessionId
                        AND session.connection_id = connection.id
                        AND connection.user_id = :userId
                        AND connection.status = 'VERIFICATION_READY'
                        AND session.expires_at > :now
                        AND session.consumed_at IS NULL
                        AND session.redirect_nonce_consumed_at IS NULL
                    """,
            nativeQuery = true)
    int issueRedirectNonce(
            @Param("userId") UUID userId,
            @Param("sessionId") UUID sessionId,
            @Param("nonceHash") String nonceHash,
            @Param("expiresAt") OffsetDateTime expiresAt,
            @Param("now") OffsetDateTime now);

    @Modifying
    @Transactional
    @Query(
            value =
                    """
                    UPDATE mail_import_verification_sessions session
                    SET redirect_nonce_consumed_at = :now
                    FROM mail_import_connections connection
                    WHERE session.redirect_nonce_hash = :nonceHash
                        AND session.connection_id = connection.id
                        AND connection.user_id = :userId
                        AND connection.status = 'VERIFICATION_READY'
                        AND session.redirect_nonce_expires_at > :now
                        AND session.redirect_nonce_consumed_at IS NULL
                        AND session.consumed_at IS NULL
                    """,
            nativeQuery = true)
    int consumeRedirectNonce(
            @Param("userId") UUID userId,
            @Param("nonceHash") String nonceHash,
            @Param("now") OffsetDateTime now);

    @Modifying
    @Transactional
    @Query(
            value =
                    """
                    UPDATE mail_import_verification_sessions session
                    SET consumed_at = :now
                    FROM mail_import_connections connection
                    WHERE session.id = :sessionId
                        AND session.connection_id = connection.id
                        AND connection.user_id = :userId
                        AND connection.status = 'VERIFICATION_READY'
                        AND session.expires_at > :now
                        AND session.consumed_at IS NULL
                        AND session.redirect_nonce_consumed_at IS NULL
                    """,
            nativeQuery = true)
    int consumeVerificationRedirect(
            @Param("userId") UUID userId,
            @Param("sessionId") UUID sessionId,
            @Param("now") OffsetDateTime now);
}
