package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access to content-free message audit records. */
public interface MailMessageJpaRepository extends JpaRepository<MailImportMessageEntity, UUID> {
    Optional<MailImportMessageEntity> findByUserIdAndMessageFingerprint(
            UUID userId, String messageFingerprint);

    /**
     * Bulk-loads unexpired message audit records for the given user and external Gmail message IDs so
     * already-processed messages can skip redundant Gmail metadata and raw fetches.
     */
    @Query(
            """
            select m from MailImportMessageEntity m
            where m.userId = :userId
                and m.externalMessageId in :externalMessageIds
                and m.auditExpiresAt > :now
            """)
    List<MailImportMessageEntity> findActiveByUserIdAndExternalMessageIdIn(
            @Param("userId") UUID userId,
            @Param("externalMessageIds") Collection<String> externalMessageIds,
            @Param("now") OffsetDateTime now);
}
