package kakeibo.contexts.dataportability.backup.application;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.dataportability.backup.domain.RestoreSession;
import kakeibo.contexts.dataportability.backup.domain.RestoreSessionRepository;
import kakeibo.contexts.dataportability.backup.domain.RestoreStatus;
import kakeibo.contexts.dataportability.backup.domain.RestoreStrategy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Application service querying restore sessions and past restoration history. */
@Service
public class RestoreQueryService {

    private final RestoreSessionRepository restoreSessions;

    /** Constructs the restore query service. */
    public RestoreQueryService(RestoreSessionRepository restoreSessions) {
        this.restoreSessions = restoreSessions;
    }

    /** Finds a specific restore session belonging to the user. */
    @Transactional(readOnly = true)
    public Optional<RestoreSessionSummary> getSession(UUID userId, UUID sessionId) {
        return restoreSessions.findByIdAndUserId(sessionId, userId).map(this::toSummary);
    }

    /** Lists past restore sessions for the user. */
    @Transactional(readOnly = true)
    public List<RestoreSessionSummary> listHistory(UUID userId, int limit) {
        return restoreSessions.findByUserId(userId, limit).stream().map(this::toSummary).toList();
    }

    private RestoreSessionSummary toSummary(RestoreSession session) {
        return new RestoreSessionSummary(
                session.id(),
                session.strategy(),
                session.status(),
                session.manifestJson(),
                session.previewJson(),
                session.errorMessage(),
                session.createdAt(),
                session.completedAt());
    }

    /** Summary view of a restore session. */
    public record RestoreSessionSummary(
            UUID id,
            RestoreStrategy strategy,
            RestoreStatus status,
            String manifestJson,
            String previewJson,
            String errorMessage,
            OffsetDateTime createdAt,
            OffsetDateTime completedAt) {}
}
