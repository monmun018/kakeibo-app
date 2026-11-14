package kakeibo.contexts.imports.mail.infrastructure.persistence;

import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access to run-local idempotency records. */
public interface MailRunItemJpaRepository extends JpaRepository<MailImportRunItemEntity, UUID> {
    boolean existsByRunIdAndMessageFingerprint(UUID runId, String messageFingerprint);

    long countByRunId(UUID runId);

    /**
     * Resolves the external Gmail message identifiers already committed for the specified run and
     * user so partial-page continuations and retries do not re-fetch completed messages.
     */
    @Query(
            """
            select m.externalMessageId
            from MailImportRunItemEntity ri, MailImportMessageEntity m
            where ri.runId = :runId
                and m.userId = :userId
                and m.messageFingerprint = ri.messageFingerprint
            """)
    Set<String> findProcessedExternalMessageIdsByRunIdAndUserId(
            @Param("runId") UUID runId, @Param("userId") UUID userId);
}
