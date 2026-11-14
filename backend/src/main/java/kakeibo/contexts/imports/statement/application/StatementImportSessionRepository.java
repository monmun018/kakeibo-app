package kakeibo.contexts.imports.statement.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.statement.application.StatementImportCommandService.ImportPreviewResult;

/** Persists and restores Statement Import preview sessions without exposing storage entities. */
public interface StatementImportSessionRepository {

    /** Persists a new preview and returns its generated identity and retention timestamps. */
    StoredSession save(NewSession session);

    /** Finds an unexpired preview owned by the committing user. */
    Optional<StoredSession> findActive(UUID sessionId, UUID userId, OffsetDateTime now);

    /** Records the owned Ledger account selected by a successful commit. */
    void assignAccount(UUID sessionId, UUID userId, UUID accountId);

    /** Returns one page of a user's retained import sessions in reverse creation order. */
    SessionPage findHistory(UUID userId, int page, int size);

    /** Finds one retained import session owned by the requesting user. */
    Optional<StoredSession> findById(UUID sessionId, UUID userId);

    /**
     * Carries a persistence-neutral preview before the repository assigns identity and timestamps.
     */
    record NewSession(UUID userId, String profile, ImportPreviewResult preview, byte[] rawBytes) {}

    /** Carries a restored preview and the session facts required by command and query workflows. */
    record StoredSession(
            UUID id,
            UUID accountId,
            String parserVersion,
            String profile,
            OffsetDateTime createdAt,
            OffsetDateTime expiresAt,
            ImportPreviewResult preview) {}

    /** Carries a bounded page of stored sessions. */
    record SessionPage(List<StoredSession> items, int page, int size, long total) {}
}
