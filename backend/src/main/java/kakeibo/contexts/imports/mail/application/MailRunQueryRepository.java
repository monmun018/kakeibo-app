package kakeibo.contexts.imports.mail.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read boundary for user-owned manual import run status and history. */
public interface MailRunQueryRepository {
    /** Returns one run projection only when it belongs to the supplied user. */
    Optional<RunView> findByUserId(UUID userId, UUID runId);

    /** Returns a reverse-chronological page of the user's run history. */
    List<RunView> findByUserId(UUID userId, int page, int size);

    /** Stable run projection suitable for the authenticated API. */
    record RunView(
            UUID id,
            String range,
            String status,
            int attemptCount,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {}
}
